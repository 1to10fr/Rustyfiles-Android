//! The small file operations of the Android app: rename, new folder / file, volume space.
//! Copy, move and delete (with progress, pause, cancel and conflicts) are in `transfer.rs`.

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
    fn rename_make_and_keep_both() {
        let d = std::env::temp_dir().join(format!("rfa-ops-{}", std::process::id()));
        let _ = fs::remove_dir_all(&d);
        fs::create_dir_all(&d).unwrap();
        let dir = d.display().to_string();
        let a = make_folder(dir.clone(), "a".into()).unwrap();
        let b = make_folder(dir.clone(), "a".into()).unwrap();
        assert!(a.ends_with("/a") && b.ends_with("/a (2)"));
        let f = make_file(dir.clone(), "n.txt".into()).unwrap();
        let g = make_file(dir.clone(), "n.txt".into()).unwrap();
        assert!(f.ends_with("n.txt") && g.ends_with("n (2).txt"));
        let r = rename_item(f, "z.txt".into()).unwrap();
        assert!(Path::new(&r).exists() && path_exists(r.clone()));
        assert!(rename_item(g, "z.txt".into()).is_err());
        assert!(rename_item(r, "a/b".into()).is_err());
        assert_eq!(parent_of(a), Some(dir));
        let _ = fs::remove_dir_all(&d);
    }
}
