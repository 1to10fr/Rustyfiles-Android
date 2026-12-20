//! The transfer engine: copy, move and delete with progress, pause, cancel, one question for the
//! name clashes, and the undo pairs. Ported from `crates/rf-linux/src/ops.rs` of rustyfiles (MIT),
//! the engine the Linux build uses (Android runs the same kernel calls), with the speed meter and
//! the speed history of `rf_core::transfer` that the desktop app's Status Center draws.
//!
//! Differences made for phones: no `fsync` after every file (on flash storage that alone makes a
//! folder of small files crawl; the temp-file-then-rename keeps a half-copied file from ever being
//! shown under its real name), a smaller buffer and a lower thread priority on low-memory phones.

use std::fs;
use std::io::{Read, Write};
use std::os::unix::fs::{MetadataExt, PermissionsExt};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering};
use std::sync::{Arc, Condvar, Mutex, MutexGuard};
use std::time::{Duration, Instant};

use rf_core::transfer::{eta_secs, normalized, SpeedHistory, SpeedMeter};

use crate::FsError;

static LOW_MEMORY: AtomicBool = AtomicBool::new(false);

/// Call once at start-up. `low_memory`: the phone says it is a low-RAM device. Caps the worker
/// threads of the scans (search, folder sizes, disk usage) and shrinks the copy buffer.
#[uniffi::export]
pub fn init_runtime(low_memory: bool) {
    // the original guesses legacy code pages for a Turkish user; here the phone's own language is not known to it
    rf_core::textload::set_locale_hint(None);
    LOW_MEMORY.store(low_memory, Ordering::Relaxed);
    let cpus = std::thread::available_parallelism().map(|n| n.get()).unwrap_or(2);
    let threads = if low_memory { cpus.min(2) } else { cpus.min(4) }.max(1);
    let _ = rayon::ThreadPoolBuilder::new().num_threads(threads).thread_name(|i| format!("rf-worker-{i}")).build_global();
}

#[derive(Clone, Copy, PartialEq, Eq, Debug, uniffi::Enum)]
pub enum JobKind {
    Copy,
    Move,
    Delete,
    /// unpacking an archive
    Extract,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug, uniffi::Enum)]
pub enum JobState {
    /// counting what there is to do
    Scanning,
    /// waiting for the answer to `conflicts()`: call `resolve`
    AskConflicts,
    Running,
    Paused,
    Done,
    Cancelled,
    /// finished, but some items failed: see `errors`
    Failed,
}

/// What to do with every item that is already at the destination.
#[derive(Clone, Copy, PartialEq, Eq, Debug, uniffi::Enum)]
pub enum ConflictPolicy {
    Replace,
    Skip,
    KeepBoth,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct ConflictInfo {
    pub name: String,
    pub src_is_dir: bool,
    pub dst_is_dir: bool,
    pub src_size: u64,
    pub dst_size: u64,
    pub src_modified_ms: i64,
    pub dst_modified_ms: i64,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct MovedPair {
    pub from: String,
    pub to: String,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct JobStatus {
    pub kind: JobKind,
    pub state: JobState,
    pub done_items: u32,
    pub total_items: u32,
    pub done_bytes: u64,
    pub total_bytes: u64,
    /// the name being worked on
    pub current: String,
    pub bytes_per_sec: Option<f64>,
    pub eta_secs: Option<f64>,
    /// the last minute's speed, 0..1 per bar, newest last (for the small graph)
    pub history: Vec<f32>,
    pub errors: Vec<String>,
    pub dest: String,
    /// the archive is encrypted and the password was missing or wrong: ask for it and start again
    pub password_needed: bool,
}

struct Shared {
    state: JobState,
    current: String,
    errors: Vec<String>,
    conflicts: Vec<ConflictInfo>,
    answer: Option<ConflictPolicy>,
    results: Vec<(PathBuf, PathBuf)>,
    password_needed: bool,
    meter: SpeedMeter,
    history: SpeedHistory,
}

struct ExtractArgs {
    archive: PathBuf,
    only: Vec<String>,
    password: Option<String>,
    /// into a folder named after the archive unless all of it is under one folder already
    smart: bool,
}

struct Inner {
    extract: Option<ExtractArgs>,
    kind: JobKind,
    dest: String,
    cancel: AtomicBool,
    paused: AtomicBool,
    done_items: AtomicU32,
    total_items: AtomicU32,
    done_bytes: AtomicU64,
    total_bytes: AtomicU64,
    shared: Mutex<Shared>,
    cv: Condvar,
    started: Instant,
}

fn lock<T>(m: &Mutex<T>) -> MutexGuard<'_, T> {
    m.lock().unwrap_or_else(|e| e.into_inner())
}

impl Inner {
    fn cancelled(&self) -> bool {
        // a paused job waits here
        while self.paused.load(Ordering::Relaxed) && !self.cancel.load(Ordering::Relaxed) {
            std::thread::sleep(Duration::from_millis(100));
        }
        self.cancel.load(Ordering::Relaxed)
    }
    fn set_state(&self, s: JobState) {
        lock(&self.shared).state = s;
    }
    fn step(&self, name: &Path) {
        let total = self.total_items.load(Ordering::Relaxed).max(1);
        let done = (self.done_items.load(Ordering::Relaxed) + 1).min(total);
        self.done_items.store(done, Ordering::Relaxed);
        if let Some(n) = name.file_name() {
            lock(&self.shared).current = n.to_string_lossy().into_owned();
        }
    }
    fn add_bytes(&self, n: u64) {
        self.done_bytes.fetch_add(n, Ordering::Relaxed);
    }
    /// Bytes that will not go through the engine after all (an item renamed instead of copied):
    /// they leave the total, so the bar stays right without the speed meter seeing them arrive at once.
    fn drop_bytes(&self, n: u64) {
        let done = self.done_bytes.load(Ordering::Relaxed);
        let t = self.total_bytes.load(Ordering::Relaxed);
        self.total_bytes.store(t.saturating_sub(n).max(done), Ordering::Relaxed);
    }
    fn fail(&self, p: &Path, e: &std::io::Error) {
        lock(&self.shared).errors.push(format!("{}: {e}", p.display()));
    }
    fn failed_so_far(&self) -> usize {
        lock(&self.shared).errors.len()
    }
}

#[derive(Default)]
struct Totals {
    items: u32,
    bytes: u64,
}

fn measure(p: &Path, t: &mut Totals) {
    let Ok(md) = fs::symlink_metadata(p) else { return };
    t.items += 1;
    if md.is_dir() {
        if let Ok(rd) = fs::read_dir(p) {
            for e in rd.flatten() {
                measure(&e.path(), t);
            }
        }
    } else {
        t.bytes += md.len();
    }
}

fn exists(p: &Path) -> bool {
    fs::symlink_metadata(p).is_ok()
}

fn split_ext(name: &str) -> (&str, &str) {
    match name.rfind('.') {
        Some(i) if i > 0 => (&name[..i], &name[i + 1..]),
        _ => (name, ""),
    }
}

/// `name (2).ext`, `name (3).ext`… the first free in `dir`, also skipping the names in `taken`.
fn free_name(dir: &Path, name: &str, is_dir: bool, taken: &[PathBuf]) -> PathBuf {
    let (stem, ext) = if is_dir { (name, "") } else { split_ext(name) };
    for n in 2..100_000 {
        let candidate = if ext.is_empty() { format!("{stem} ({n})") } else { format!("{stem} ({n}).{ext}") };
        let p = dir.join(candidate);
        if !exists(&p) && !taken.contains(&p) {
            return p;
        }
    }
    dir.join(name)
}

fn remove_any(p: &Path) -> std::io::Result<()> {
    let md = fs::symlink_metadata(p)?;
    if md.is_dir() { fs::remove_dir_all(p) } else { fs::remove_file(p) }
}

fn buffer_size() -> usize {
    if LOW_MEMORY.load(Ordering::Relaxed) { 256 << 10 } else { 1 << 20 }
}

/// Copies one file's bytes, permissions and times; a link as a link. Ok(false): cancelled.
fn copy_file(src: &Path, dst: &Path, job: &Inner) -> std::io::Result<bool> {
    let md = fs::symlink_metadata(src)?;
    if md.file_type().is_symlink() {
        let target = fs::read_link(src)?;
        if exists(dst) {
            fs::remove_file(dst)?;
        }
        std::os::unix::fs::symlink(target, dst)?;
        return Ok(true);
    }
    let mut from = fs::File::open(src)?;
    let tmp = dst.with_file_name(format!(".{}.rf-part", dst.file_name().unwrap_or_default().to_string_lossy()));
    let mut to = fs::OpenOptions::new().write(true).create(true).truncate(true).open(&tmp)?;
    let mut buf = vec![0u8; buffer_size().min((md.len() as usize).max(4096))];
    loop {
        if job.cancelled() {
            drop(to);
            let _ = fs::remove_file(&tmp);
            return Ok(false);
        }
        let n = from.read(&mut buf)?;
        if n == 0 {
            break;
        }
        to.write_all(&buf[..n])?;
        job.add_bytes(n as u64);
    }
    to.set_permissions(fs::Permissions::from_mode(md.mode() & 0o7777)).ok();
    if let (Ok(a), Ok(m)) = (md.accessed(), md.modified()) {
        let _ = to.set_times(fs::FileTimes::new().set_accessed(a).set_modified(m));
    }
    drop(to);
    fs::rename(&tmp, dst)?;
    Ok(true)
}

/// Copies `src` (file or folder) to `dst`, merging into a folder that is there. false: cancelled.
fn copy_tree(src: &Path, dst: &Path, job: &Inner) -> bool {
    if job.cancelled() {
        return false;
    }
    let md = match fs::symlink_metadata(src) {
        Ok(m) => m,
        Err(e) => {
            job.fail(src, &e);
            return true;
        }
    };
    if md.is_dir() {
        if !dst.is_dir() {
            if exists(dst) {
                if let Err(e) = fs::remove_file(dst) {
                    job.fail(dst, &e);
                    return true;
                }
            }
            if let Err(e) = fs::create_dir(dst) {
                job.fail(dst, &e);
                return true;
            }
        }
        job.step(src);
        let entries: Vec<_> = match fs::read_dir(src) {
            Ok(rd) => rd.flatten().map(|e| e.path()).collect(),
            Err(e) => {
                job.fail(src, &e);
                return true;
            }
        };
        for child in entries {
            let Some(name) = child.file_name() else { continue };
            if !copy_tree(&child, &dst.join(name), job) {
                return false;
            }
        }
        let _ = fs::set_permissions(dst, fs::Permissions::from_mode(md.mode() & 0o7777));
        true
    } else {
        if dst.is_dir() && !md.file_type().is_symlink() {
            if let Err(e) = fs::remove_dir_all(dst) {
                job.fail(dst, &e);
                return true;
            }
        }
        match copy_file(src, dst, job) {
            Ok(true) => {
                job.step(src);
                true
            }
            Ok(false) => false,
            Err(e) => {
                job.fail(src, &e);
                true
            }
        }
    }
}

fn delete_tree(p: &Path, job: &Inner) -> bool {
    if job.cancelled() {
        return false;
    }
    let md = match fs::symlink_metadata(p) {
        Ok(m) => m,
        Err(e) => {
            if e.kind() != std::io::ErrorKind::NotFound {
                job.fail(p, &e);
            }
            return true;
        }
    };
    if md.is_dir() {
        if let Ok(rd) = fs::read_dir(p) {
            for e in rd.flatten() {
                if !delete_tree(&e.path(), job) {
                    return false;
                }
            }
        }
        if let Err(e) = fs::remove_dir(p) {
            job.fail(p, &e);
        }
    } else if let Err(e) = fs::remove_file(p) {
        job.fail(p, &e);
    } else {
        job.add_bytes(md.len());
    }
    job.step(p);
    true
}

fn ms(t: Option<std::time::SystemTime>) -> i64 {
    t.and_then(|t| t.duration_since(std::time::UNIX_EPOCH).ok()).map_or(0, |d| d.as_millis() as i64)
}

/// The whole job, on its own thread. Ok(()) also when cancelled: the state says which.
fn run(job: &Inner, sources: Vec<PathBuf>, dest_dir: PathBuf) {
    // a lower priority so the list on screen keeps scrolling while a big copy runs
    unsafe { libc::setpriority(libc::PRIO_PROCESS, 0, if LOW_MEMORY.load(Ordering::Relaxed) { 10 } else { 5 }) };
    let outcome = match &job.extract {
        Some(args) => run_extract(job, args, &dest_dir),
        None => run_inner(job, sources, &dest_dir),
    };
    let mut s = lock(&job.shared);
    s.state = match outcome {
        Err(msg) => {
            s.errors.push(msg);
            JobState::Failed
        }
        Ok(false) => JobState::Cancelled,
        Ok(true) if s.errors.is_empty() => JobState::Done,
        Ok(true) => JobState::Failed,
    };
}

fn run_inner(job: &Inner, sources: Vec<PathBuf>, dest_dir: &Path) -> Result<bool, String> {
    let kind = job.kind;
    if kind == JobKind::Delete {
        let mut totals = Totals::default();
        for p in &sources {
            measure(p, &mut totals);
        }
        job.total_items.store(totals.items, Ordering::Relaxed);
        job.total_bytes.store(totals.bytes, Ordering::Relaxed);
        job.set_state(JobState::Running);
        for p in &sources {
            if !delete_tree(p, job) {
                return Ok(false);
            }
        }
        return Ok(true);
    }

    fs::create_dir_all(dest_dir).map_err(|e| format!("{}: {e}", dest_dir.display()))?;
    // A source inside another source moves with it: left in the list, its turn would come after the
    // folder has taken it away.
    let sources: Vec<PathBuf> = if kind == JobKind::Move {
        sources
            .iter()
            .enumerate()
            .filter(|(i, s)| !sources.iter().enumerate().any(|(j, o)| j != *i && o != *s && s.starts_with(o)))
            .map(|(_, s)| s.clone())
            .collect()
    } else {
        sources.clone()
    };

    // what goes where; a copy into its own folder keeps both without asking
    let mut plan: Vec<(PathBuf, PathBuf)> = Vec::new();
    let mut conflicts: Vec<(ConflictInfo, usize)> = Vec::new();
    for src in &sources {
        let Some(name) = src.file_name() else { continue };
        let dst = dest_dir.join(name);
        if dst == *src {
            if kind == JobKind::Move {
                continue;
            }
            plan.push((src.clone(), free_name(dest_dir, &name.to_string_lossy(), src.is_dir(), &[])));
            continue;
        }
        if dest_dir.starts_with(src) {
            return Err(format!("cannot put a folder inside itself: {}", src.display()));
        }
        if exists(&dst) {
            let (sm, dm) = (fs::symlink_metadata(src).ok(), fs::symlink_metadata(&dst).ok());
            conflicts.push((
                ConflictInfo {
                    name: name.to_string_lossy().into_owned(),
                    src_is_dir: sm.as_ref().is_some_and(|m| m.is_dir()),
                    dst_is_dir: dm.as_ref().is_some_and(|m| m.is_dir()),
                    src_size: sm.as_ref().map_or(0, |m| m.len()),
                    dst_size: dm.as_ref().map_or(0, |m| m.len()),
                    src_modified_ms: ms(sm.and_then(|m| m.modified().ok())),
                    dst_modified_ms: ms(dm.and_then(|m| m.modified().ok())),
                },
                plan.len(),
            ));
        }
        plan.push((src.clone(), dst));
    }

    if !conflicts.is_empty() {
        let policy = {
            let mut s = lock(&job.shared);
            s.conflicts = conflicts.iter().map(|(c, _)| c.clone()).collect();
            s.state = JobState::AskConflicts;
            while s.answer.is_none() && !job.cancel.load(Ordering::Relaxed) {
                s = job.cv.wait_timeout(s, Duration::from_millis(200)).unwrap_or_else(|e| e.into_inner()).0;
            }
            if job.cancel.load(Ordering::Relaxed) {
                return Ok(false);
            }
            s.state = JobState::Scanning;
            s.answer.unwrap_or(ConflictPolicy::KeepBoth)
        };
        let mut skip: Vec<usize> = Vec::new();
        for (c, i) in &conflicts {
            let dst = plan[*i].1.clone();
            match policy {
                ConflictPolicy::Replace => {
                    // a folder over a folder merges; anything else is replaced
                    if c.src_is_dir != c.dst_is_dir {
                        remove_any(&dst).map_err(|e| format!("{}: {e}", dst.display()))?;
                    }
                }
                ConflictPolicy::Skip => skip.push(*i),
                ConflictPolicy::KeepBoth => {
                    plan[*i].1 = free_name(dest_dir, &c.name, c.src_is_dir, &[]);
                }
            }
        }
        skip.sort_unstable();
        for i in skip.into_iter().rev() {
            plan.remove(i);
        }
    }

    // Two sources of one name must not end at one path.
    let mut taken: Vec<PathBuf> = Vec::new();
    for (src, dst) in plan.iter_mut() {
        if taken.contains(dst) {
            let name = dst.file_name().unwrap_or_default().to_string_lossy().into_owned();
            *dst = free_name(dest_dir, &name, src.is_dir(), &taken);
        }
        taken.push(dst.clone());
    }

    let mut totals = Totals::default();
    for (src, _) in &plan {
        measure(src, &mut totals);
    }
    job.total_items.store(totals.items, Ordering::Relaxed);
    job.total_bytes.store(totals.bytes, Ordering::Relaxed);
    job.set_state(JobState::Running);

    for (src, dst) in &plan {
        if job.cancelled() {
            return Ok(false);
        }
        if kind == JobKind::Move && (!dst.is_dir() || !src.is_dir()) {
            // the same file system: a rename, at once. A file renamed over a file replaces it in
            // one step; only a folder where a file goes (or the other way) has to go first.
            if exists(dst) && dst.is_dir() != src.is_dir() {
                if let Err(e) = remove_any(dst) {
                    job.fail(dst, &e);
                    continue;
                }
            }
            match fs::rename(src, dst) {
                Ok(()) => {
                    let mut t = Totals::default();
                    measure(dst, &mut t);
                    job.drop_bytes(t.bytes);
                    let d = job.done_items.load(Ordering::Relaxed);
                    job.done_items.store(d.saturating_add(t.items.saturating_sub(1)), Ordering::Relaxed);
                    job.step(dst);
                    lock(&job.shared).results.push((src.clone(), dst.clone()));
                    continue;
                }
                Err(e) if e.raw_os_error() == Some(libc::EXDEV) => {}
                Err(e) => {
                    job.fail(src, &e);
                    continue;
                }
            }
        }
        let before = job.failed_so_far();
        if !copy_tree(src, dst, job) {
            return Ok(false);
        }
        lock(&job.shared).results.push((src.clone(), dst.clone()));
        // a move across file systems removes the source only when all of it arrived
        if kind == JobKind::Move && job.failed_so_far() == before {
            if let Err(e) = remove_any(src) {
                job.fail(src, &e);
            }
        }
    }
    Ok(true)
}

/// Unpacks an archive with `rf_archive`'s own extractor: its progress, its cancel, its name-clash rule
/// (both are kept), its protections against names that would leave the destination.
fn run_extract(job: &Inner, a: &ExtractArgs, dest: &Path) -> Result<bool, String> {
    job.set_state(JobState::Running);
    let opts = rf_archive::Options {
        password: a.password.clone(),
        only: a.only.iter().map(|p| crate::archive::norm(p)).collect(),
        max_bytes: None,
        taken: Default::default(),
    };
    let mut progress = |p: rf_archive::Progress| {
        job.total_bytes.store(p.total_bytes, Ordering::Relaxed);
        job.done_bytes.store(p.done_bytes.min(p.total_bytes.max(p.done_bytes)), Ordering::Relaxed);
        if let Some(n) = Path::new(&p.current).file_name() {
            lock(&job.shared).current = n.to_string_lossy().into_owned();
        }
    };
    let cancelled = || job.cancelled();
    let r = if a.smart {
        rf_archive::extract_smart_with(&a.archive, dest, &opts, &mut progress, &cancelled)
    } else {
        rf_archive::extract_with(&a.archive, dest, &opts, &mut progress, &cancelled).map(|s| (s, dest.to_path_buf()))
    };
    match r {
        Ok((stats, shown)) => {
            if job.cancel.load(Ordering::Relaxed) {
                return Ok(false);
            }
            job.done_items.store(stats.files as u32, Ordering::Relaxed);
            job.total_items.store(stats.files as u32, Ordering::Relaxed);
            lock(&job.shared).results.push((a.archive.clone(), shown));
            Ok(true)
        }
        Err(e) => {
            if job.cancel.load(Ordering::Relaxed) {
                return Ok(false);
            }
            match crate::archive::ArchiveError::from_anyhow(e) {
                crate::archive::ArchiveError::PasswordNeeded => {
                    lock(&job.shared).password_needed = true;
                    Err("This archive needs a password".into())
                }
                crate::archive::ArchiveError::Failed { detail } => Err(detail),
            }
        }
    }
}

/// A copy, move or delete running on its own thread. Poll `status()` (a few times a second).
#[derive(uniffi::Object)]
pub struct TransferJob {
    inner: Arc<Inner>,
}

fn start(kind: JobKind, sources: Vec<String>, dest: String) -> Arc<TransferJob> {
    start_with(kind, sources, dest, None)
}

fn start_with(kind: JobKind, sources: Vec<String>, dest: String, extract: Option<ExtractArgs>) -> Arc<TransferJob> {
    let inner = Arc::new(Inner {
        extract,
        kind,
        dest: dest.clone(),
        cancel: AtomicBool::new(false),
        paused: AtomicBool::new(false),
        done_items: AtomicU32::new(0),
        total_items: AtomicU32::new(0),
        done_bytes: AtomicU64::new(0),
        total_bytes: AtomicU64::new(0),
        shared: Mutex::new(Shared {
            state: JobState::Scanning,
            current: String::new(),
            errors: Vec::new(),
            conflicts: Vec::new(),
            answer: None,
            results: Vec::new(),
            password_needed: false,
            meter: SpeedMeter::default(),
            history: SpeedHistory::default(),
        }),
        cv: Condvar::new(),
        started: Instant::now(),
    });
    let worker = inner.clone();
    let sources: Vec<PathBuf> = sources.into_iter().map(PathBuf::from).collect();
    let spawned = std::thread::Builder::new().name("rf-transfer".into()).spawn(move || run(&worker, sources, PathBuf::from(dest)));
    if spawned.is_err() {
        let mut s = lock(&inner.shared);
        s.errors.push("could not start the worker thread".into());
        s.state = JobState::Failed;
    }
    Arc::new(TransferJob { inner })
}

#[uniffi::export]
impl TransferJob {
    #[uniffi::constructor]
    pub fn copy(sources: Vec<String>, dest_dir: String) -> Arc<Self> {
        start(JobKind::Copy, sources, dest_dir)
    }

    #[uniffi::constructor]
    pub fn relocate(sources: Vec<String>, dest_dir: String) -> Arc<Self> {
        start(JobKind::Move, sources, dest_dir)
    }

    #[uniffi::constructor]
    pub fn remove(paths: Vec<String>) -> Arc<Self> {
        start(JobKind::Delete, paths, String::new())
    }

    /// Unpacks `archive` into `dest_dir`. `inner_paths`: only those members (empty: all of it).
    /// `smart`: into a folder named after the archive, unless everything in it is under one folder.
    /// When the archive is encrypted and `password` is missing or wrong the job fails with
    /// `status().password_needed` set: ask for it and start a new job.
    #[uniffi::constructor]
    pub fn extract(archive: String, dest_dir: String, inner_paths: Vec<String>, password: Option<String>, smart: bool) -> Arc<Self> {
        let args = ExtractArgs { archive: PathBuf::from(&archive), only: inner_paths, password, smart };
        start_with(JobKind::Extract, Vec::new(), dest_dir, Some(args))
    }

    pub fn status(&self) -> JobStatus {
        let i = &self.inner;
        let now = i.started.elapsed().as_secs_f64();
        let done = i.done_bytes.load(Ordering::Relaxed);
        let total = i.total_bytes.load(Ordering::Relaxed);
        let paused = i.paused.load(Ordering::Relaxed);
        let mut s = lock(&i.shared);
        if s.state == JobState::Running && !paused {
            s.meter.push(now, done);
            s.history.push(now, done);
        }
        let rate = if paused { None } else { s.meter.rate(now) };
        let eta = eta_secs(total.saturating_sub(done), rate);
        let state = if paused && s.state == JobState::Running { JobState::Paused } else { s.state };
        JobStatus {
            kind: i.kind,
            state,
            done_items: i.done_items.load(Ordering::Relaxed),
            total_items: i.total_items.load(Ordering::Relaxed),
            done_bytes: done,
            total_bytes: total,
            current: s.current.clone(),
            bytes_per_sec: rate,
            eta_secs: eta,
            history: normalized(&s.history.bars(now)),
            errors: s.errors.clone(),
            dest: i.dest.clone(),
            password_needed: s.password_needed,
        }
    }

    /// The items already at the destination (when `status().state` is `AskConflicts`).
    pub fn conflicts(&self) -> Vec<ConflictInfo> {
        lock(&self.inner.shared).conflicts.clone()
    }

    /// Answers the name clashes, for all of them at once; the job goes on.
    pub fn resolve(&self, policy: ConflictPolicy) {
        lock(&self.inner.shared).answer = Some(policy);
        self.inner.cv.notify_all();
    }

    pub fn cancel(&self) {
        self.inner.cancel.store(true, Ordering::Relaxed);
        self.inner.cv.notify_all();
    }

    pub fn pause(&self) {
        let now = self.inner.started.elapsed().as_secs_f64();
        if !self.inner.paused.swap(true, Ordering::Relaxed) {
            lock(&self.inner.shared).meter.pause();
        }
        let _ = now;
    }

    pub fn resume(&self) {
        let now = self.inner.started.elapsed().as_secs_f64();
        if self.inner.paused.swap(false, Ordering::Relaxed) {
            lock(&self.inner.shared).meter.resume(now);
        }
    }

    /// Where each source went (for Undo), once the job is over.
    pub fn results(&self) -> Vec<MovedPair> {
        lock(&self.inner.shared).results.iter().map(|(a, b)| MovedPair { from: a.display().to_string(), to: b.display().to_string() }).collect()
    }
}

/// Undoes a finished copy (deletes the copies) or move (puts the items back). Returns how many.
#[uniffi::export]
pub fn undo_transfer(pairs: Vec<MovedPair>, was_move: bool) -> Result<u32, FsError> {
    let mut n = 0;
    for p in pairs.iter().rev() {
        let (from, to) = (Path::new(&p.from), Path::new(&p.to));
        let r = if was_move {
            if let Some(parent) = from.parent() {
                let _ = fs::create_dir_all(parent);
            }
            fs::rename(to, from)
        } else {
            remove_any(to)
        };
        match r {
            Ok(()) => n += 1,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => {}
            Err(e) => return Err(FsError::Other { path: p.to.clone(), detail: e.to_string() }),
        }
    }
    Ok(n)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn finish(job: &TransferJob, policy: Option<ConflictPolicy>) -> JobStatus {
        for _ in 0..500 {
            let s = job.status();
            match s.state {
                JobState::AskConflicts => job.resolve(policy.expect("no answer given")),
                JobState::Done | JobState::Cancelled | JobState::Failed => return s,
                _ => {}
            }
            std::thread::sleep(Duration::from_millis(10));
        }
        panic!("job did not finish");
    }

    fn tmp(name: &str) -> PathBuf {
        let d = std::env::temp_dir().join(format!("rfa-tr-{name}-{}", std::process::id()));
        let _ = fs::remove_dir_all(&d);
        fs::create_dir_all(&d).unwrap();
        d
    }

    #[test]
    fn copy_move_conflicts_delete_and_undo() {
        let d = tmp("all");
        fs::create_dir_all(d.join("src/sub")).unwrap();
        fs::write(d.join("src/sub/a.txt"), vec![7u8; 3_000_000]).unwrap();
        fs::write(d.join("src/b.txt"), b"bee").unwrap();
        fs::create_dir_all(d.join("out")).unwrap();
        let src = d.join("src").display().to_string();
        let out = d.join("out").display().to_string();

        let s = finish(&TransferJob::copy(vec![src.clone()], out.clone()), None);
        assert_eq!(s.state, JobState::Done, "{:?}", s.errors);
        assert_eq!(s.total_bytes, 3_000_003);
        assert_eq!(s.done_bytes, 3_000_003);
        assert_eq!(fs::read(d.join("out/src/sub/a.txt")).unwrap().len(), 3_000_000);

        // again: a clash, keep both
        let s = finish(&TransferJob::copy(vec![src.clone()], out.clone()), Some(ConflictPolicy::KeepBoth));
        assert_eq!(s.state, JobState::Done);
        assert!(d.join("out/src (2)/b.txt").exists());

        // skip leaves it as it is
        let job = TransferJob::copy(vec![src.clone()], out.clone());
        let s = finish(&job, Some(ConflictPolicy::Skip));
        assert_eq!(s.state, JobState::Done);
        assert!(!d.join("out/src (3)").exists());
        assert!(job.results().is_empty());

        // move, then undo
        let job = TransferJob::relocate(vec![d.join("out/src (2)").display().to_string()], d.display().to_string());
        let s = finish(&job, None);
        assert_eq!(s.state, JobState::Done);
        assert!(d.join("src (2)/b.txt").exists() && !d.join("out/src (2)").exists());
        let pairs = job.results();
        assert_eq!(undo_transfer(pairs, true).unwrap(), 1);
        assert!(d.join("out/src (2)/b.txt").exists());

        // cancel before it starts leaves no part files
        let job = TransferJob::copy(vec![src.clone()], d.join("out2").display().to_string());
        job.cancel();
        let s = finish(&job, None);
        assert!(matches!(s.state, JobState::Cancelled | JobState::Done));
        assert!(fs::read_dir(d.join("out2")).map(|r| r.flatten().all(|e| !e.file_name().to_string_lossy().ends_with(".rf-part"))).unwrap_or(true));

        // a folder inside itself is refused
        let s = finish(&TransferJob::copy(vec![src.clone()], d.join("src/sub").display().to_string()), None);
        assert_eq!(s.state, JobState::Failed);

        // delete
        let s = finish(&TransferJob::remove(vec![d.join("out").display().to_string()]), None);
        assert_eq!(s.state, JobState::Done, "{:?}", s.errors);
        assert!(!d.join("out").exists());
        let _ = fs::remove_dir_all(&d);
    }

    #[test]
    fn extract_with_progress_and_a_password() {
        let d = tmp("extract");
        fs::create_dir_all(d.join("pack/inner")).unwrap();
        fs::write(d.join("pack/inner/a.txt"), vec![1u8; 200_000]).unwrap();
        fs::write(d.join("pack/b.txt"), b"bee").unwrap();
        let zip = d.join("pack.zip").display().to_string();
        crate::archive::compress_archive(vec![d.join("pack").display().to_string()], zip.clone(), crate::ArchiveFormat::Zip, 5, Some("pw".into()), None, None).unwrap();
        let out = d.join("out").display().to_string();

        // no password: it says so
        let s = finish(&TransferJob::extract(zip.clone(), out.clone(), vec![], None, true), None);
        assert_eq!(s.state, JobState::Failed);
        assert!(s.password_needed, "{:?}", s.errors);

        // with it
        let job = TransferJob::extract(zip.clone(), out.clone(), vec![], Some("pw".into()), true);
        let s = finish(&job, None);
        assert_eq!(s.state, JobState::Done, "{:?}", s.errors);
        assert!(!s.password_needed);
        let shown = job.results().pop().unwrap().to;
        assert!(Path::new(&shown).exists(), "{shown}");
        assert_eq!(fs::read(d.join("out/pack/inner/a.txt")).unwrap().len(), 200_000);

        // only one member
        let s = finish(&TransferJob::extract(zip, d.join("one").display().to_string(), vec!["pack/b.txt".into()], Some("pw".into()), false), None);
        assert_eq!(s.state, JobState::Done, "{:?}", s.errors);
        assert!(d.join("one/pack/b.txt").exists() && !d.join("one/pack/inner").exists());
        let _ = fs::remove_dir_all(&d);
    }
}
