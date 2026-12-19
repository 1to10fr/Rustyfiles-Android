//! File operations for the Android app: copy, move, delete, rename, new folder / file.
//! The macOS app leaves these to Foundation; on Android (with "All files access") plain
//! `std::fs` is the fastest way, so they live here and run off the UI thread.

use std::fs;
use std::path::{Path, PathBuf};

use crate::FsError;

fn io(path: &Path, e: std::io::Error) -> FsError {
    let p = path.display().to_string();
    match e.kind() {
        std::io::ErrorKind::NotFound => FsError::NotFound { path: p },
        std::io::ErrorKind::PermissionDenied => FsError::PermissionDenied { path: p },
        _ => FsError::Other { path: p, detail: e.to_string() },
    }
}

/// `name`, or `name (2)`, `name (3)`… the first that is free in `dir` (keep both).
fn free_name(dir: &Path, name: &str) -> PathBuf {
    let first = dir.join(name);
    if fs::symlink_metadata(&first).is_err() {
        return first;
    }
    let (stem, ext) = match name.rfind('.') {
        Some(i) if i > 0 => (&name[..i], &name[i..]),
        _ => (name, ""),
    };
    (2u32..).map(|n| dir.join(format!("{stem} ({n}){ext}"))).find(|p| fs::symlink_metadata(p).is_err()).unwrap()
}

fn copy_rec(from: &Path, to: &Path, bytes: &mut u64) -> Result<(), FsError> {
    let meta = fs::symlink_metadata(from).map_err(|e| io(from, e))?;
    if meta.is_dir() {
        // copying a folder into itself would never end
        if to.starts_with(from) {
            return Err(FsError::Other { path: from.display().to_string(), detail: "cannot copy a folder into itself".into() });
        }
        fs::create_dir_all(to).map_err(|e| io(to, e))?;
        for e in fs::read_dir(from).map_err(|e| io(from, e))?.flatten() {
            copy_rec(&e.path(), &to.join(e.file_name()), bytes)?;
        }
    } else if meta.file_type().is_symlink() {
        if let Ok(target) = fs::read_link(from) {
            #[cfg(unix)]
            std::os::unix::fs::symlink(target, to).map_err(|e| io(to, e))?;
        }
    } else {
        *bytes += fs::copy(from, to).map_err(|e| io(to, e))?;
    }
    Ok(())
}

fn each_target(sources: &[String], dest_dir: &str) -> Result<Vec<(PathBuf, PathBuf)>, FsError> {
    let dest = Path::new(dest_dir);
    if !dest.is_dir() {
        return Err(FsError::NotFound { path: dest_dir.to_string() });
    }
    Ok(sources
        .iter()
        .filter_map(|s| {
            let from = PathBuf::from(s);
            let name = from.file_name()?.to_string_lossy().into_owned();
            Some((from, free_name(dest, &name)))
        })
        .collect())
}

/// Copies files and folders into `dest_dir`; a name already there is kept and the copy gets
/// `name (2)`. Returns the bytes copied.
#[uniffi::export]
pub fn copy_items(sources: Vec<String>, dest_dir: String) -> Result<u64, FsError> {
    let mut bytes = 0;
    for (from, to) in each_target(&sources, &dest_dir)? {
        copy_rec(&from, &to, &mut bytes)?;
    }
    Ok(bytes)
}

/// Moves files and folders into `dest_dir` (a rename on the same volume, copy then delete
/// across volumes). Returns the number of items moved.
#[uniffi::export]
pub fn move_items(sources: Vec<String>, dest_dir: String) -> Result<u32, FsError> {
    let mut n = 0;
    for (from, to) in each_target(&sources, &dest_dir)? {
        if fs::rename(&from, &to).is_err() {
            let mut bytes = 0;
            copy_rec(&from, &to, &mut bytes)?;
            remove(&from)?;
        }
        n += 1;
    }
    Ok(n)
}

fn remove(p: &Path) -> Result<(), FsError> {
    let m = fs::symlink_metadata(p).map_err(|e| io(p, e))?;
    if m.is_dir() { fs::remove_dir_all(p) } else { fs::remove_file(p) }.map_err(|e| io(p, e))
}

/// Deletes for good (Android has no Recycle Bin). Returns the number of items deleted.
#[uniffi::export]
pub fn delete_items(paths: Vec<String>) -> Result<u32, FsError> {
    for p in &paths {
        remove(Path::new(p))?;
    }
    Ok(paths.len() as u32)
}

/// Renames `path` to `new_name` in the same folder; returns the new path.
#[uniffi::export]
pub fn rename_item(path: String, new_name: String) -> Result<String, FsError> {
    let from = PathBuf::from(&path);
    if new_name.is_empty() || new_name.contains('/') || new_name.contains('\0') {
        return Err(FsError::Other { path, detail: "invalid name".into() });
    }
    let to = from.with_file_name(&new_name);
    if to != from && fs::symlink_metadata(&to).is_ok() {
        return Err(FsError::Other { path: to.display().to_string(), detail: "a file with this name already exists".into() });
    }
    fs::rename(&from, &to).map_err(|e| io(&from, e))?;
    Ok(to.display().to_string())
}

/// Makes a folder `name` in `parent` (`name (2)` if taken); returns its path.
#[uniffi::export]
pub fn make_folder(parent: String, name: String) -> Result<String, FsError> {
    let p = free_name(Path::new(&parent), &name);
    fs::create_dir(&p).map_err(|e| io(&p, e))?;
    Ok(p.display().to_string())
}

/// Makes an empty file `name` in `parent` (`name (2)` if taken); returns its path.
#[uniffi::export]
pub fn make_file(parent: String, name: String) -> Result<String, FsError> {
    let p = free_name(Path::new(&parent), &name);
    fs::File::create(&p).map_err(|e| io(&p, e))?;
    Ok(p.display().to_string())
}

/// Whether `path` exists (a link counts even when it dangles).
#[uniffi::export]
pub fn path_exists(path: String) -> bool {
    fs::symlink_metadata(path).is_ok()
}

/// The parent folder of `path`, if it has one.
#[uniffi::export]
pub fn parent_of(path: String) -> Option<String> {
    Path::new(&path).parent().map(|p| p.display().to_string()).filter(|s| !s.is_empty())
}

/// Free and total bytes of the volume holding `path`, from statvfs; (0, 0) when unknown.
#[uniffi::export]
pub fn volume_space(path: String) -> Vec<u64> {
    use std::ffi::CString;
    let Ok(c) = CString::new(path) else { return vec![0, 0] };
    let mut st: libc::statvfs = unsafe { std::mem::zeroed() };
    if unsafe { libc::statvfs(c.as_ptr(), &mut st) } != 0 {
        return vec![0, 0];
    }
    let bs = st.f_frsize as u64;
    vec![st.f_bavail as u64 * bs, st.f_blocks as u64 * bs]
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn copy_move_delete_keep_both() {
        let d = std::env::temp_dir().join(format!("rfa-ops-{}", std::process::id()));
        let _ = fs::remove_dir_all(&d);
        fs::create_dir_all(d.join("a/sub")).unwrap();
        fs::write(d.join("a/sub/f.txt"), b"hello").unwrap();
        fs::create_dir_all(d.join("b")).unwrap();
        let a = d.join("a").display().to_string();
        let b = d.join("b").display().to_string();
        assert_eq!(copy_items(vec![a.clone()], b.clone()).unwrap(), 5);
        assert_eq!(copy_items(vec![a.clone()], b.clone()).unwrap(), 5);
        assert!(d.join("b/a/sub/f.txt").exists() && d.join("b/a (2)/sub/f.txt").exists());
        assert_eq!(move_items(vec![d.join("b/a (2)").display().to_string()], d.display().to_string()).unwrap(), 1);
        assert!(d.join("a (2)/sub/f.txt").exists());
        let r = rename_item(d.join("a (2)").display().to_string(), "z".into()).unwrap();
        assert!(Path::new(&r).exists());
        assert_eq!(delete_items(vec![r, a]).unwrap(), 2);
        assert!(!d.join("z").exists());
        assert!(copy_items(vec![b.clone()], d.join("b/x").display().to_string()).is_err());
        let _ = fs::remove_dir_all(&d);
    }
}
