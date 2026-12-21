//! What the viewer shows for text and documents. The text is read with the original's encoding
//! detection (`rf_core::textload`: BOMs, UTF-16, UTF-8, legacy code pages); Word, Excel and
//! PowerPoint files, OpenDocument, RTF, HTML and SQLite databases go through the `docs` module of
//! `rf-win`, which is pure parsing and is compiled here as it is.

use std::io::Read;
use std::path::Path;

use crate::FsError;

#[path = "../../../upstream/crates/rf-win/src/docs/mod.rs"]
#[allow(dead_code)]
mod docs;

/// Word 97–2003 (`.doc`): text and tables, from the compound file.
#[path = "preview_legacy.rs"]
mod legacy;

fn io(path: &str, e: std::io::Error) -> FsError {
    match e.kind() {
        std::io::ErrorKind::NotFound => FsError::NotFound { path: path.into() },
        std::io::ErrorKind::PermissionDenied => FsError::PermissionDenied { path: path.into() },
        _ => FsError::Other { path: path.into(), detail: e.to_string() },
    }
}

#[derive(Debug, uniffi::Record)]
pub struct TextPreview {
    pub text: String,
    /// "UTF-8", "UTF-16LE", "windows-1254"…
    pub encoding: String,
    /// the file is longer than what was read
    pub truncated: bool,
    /// it does not look like text (NUL bytes in a one-byte encoding)
    pub binary: bool,
    pub size: u64,
}

/// The first `max_bytes` of a file as text, in the encoding it seems to be in.
#[uniffi::export]
pub fn read_text_preview(path: String, max_bytes: u64) -> Result<TextPreview, FsError> {
    let f = std::fs::File::open(&path).map_err(|e| io(&path, e))?;
    let size = f.metadata().map_err(|e| io(&path, e))?.len();
    let mut bytes = Vec::new();
    f.take(max_bytes).read_to_end(&mut bytes).map_err(|e| io(&path, e))?;
    let (text, enc) = rf_core::textload::detect_and_decode(&bytes);
    let binary = !enc.starts_with("UTF-16") && bytes.iter().take(8192).any(|&b| b == 0);
    Ok(TextPreview { text: if binary { String::new() } else { text }, encoding: enc.to_string(), truncated: size > bytes.len() as u64, binary, size })
}

/// A short name of what kind of document `path` is, if the viewer can turn it into text.
#[uniffi::export]
pub fn document_kind(path: String) -> Option<String> {
    let p = Path::new(&path);
    let ext = p.extension()?.to_string_lossy().to_lowercase();
    let mut head = [0u8; 32];
    let n = std::fs::File::open(p).ok()?.read(&mut head).ok()?;
    use docs::Kind;
    if legacy::is_word97(&ext, &head[..n]) {
        return Some("Word 97–2003 document".to_string());
    }
    Some(
        match docs::kind_of(&ext, &head[..n])? {
            Kind::Docx => "Word document",
            Kind::Xlsx => "Excel workbook",
            Kind::Pptx => "PowerPoint presentation",
            Kind::Odf => "OpenDocument file",
            Kind::Udf => "UYAP document",
            Kind::Rtf => "Rich text document",
            Kind::Html => "Web page",
            Kind::Sqlite => "SQLite database",
            Kind::Minidump => "Memory dump",
            Kind::Prefetch => "Prefetch file",
        }
        .to_string(),
    )
}

#[derive(Debug, uniffi::Record)]
pub struct DocPreview {
    /// Markdown, or cleaned HTML when `is_html`
    pub text: String,
    pub is_html: bool,
}

/// A document's text and structure (no pictures, fonts or page layout).
#[uniffi::export]
pub fn read_document(path: String) -> Result<DocPreview, FsError> {
    let p = Path::new(&path);
    let ext = p.extension().map(|e| e.to_string_lossy().to_lowercase()).unwrap_or_default();
    let mut head = [0u8; 32];
    let n = std::fs::File::open(p).map_err(|e| io(&path, e))?.read(&mut head).map_err(|e| io(&path, e))?;
    if legacy::is_word97(&ext, &head[..n]) {
        return match legacy::read(p) {
            Ok(text) => Ok(DocPreview { text, is_html: false }),
            Err(e) => Err(FsError::Other { path, detail: format!("{e:#}") }),
        };
    }
    let Some(kind) = docs::kind_of(&ext, &head[..n]) else {
        return Err(FsError::Other { path, detail: "not a document the viewer can read".into() });
    };
    let tr = |s: &'static str| rf_core::tr::tr(s).to_string();
    match docs::read(p, kind, &tr) {
        Ok(docs::Doc::Markdown(text)) => Ok(DocPreview { text, is_html: false }),
        Ok(docs::Doc::Html(text)) => Ok(DocPreview { text, is_html: true }),
        Err(e) => Err(FsError::Other { path, detail: format!("{e:#}") }),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn text_in_two_encodings_a_binary_and_an_html_page() {
        let d = std::env::temp_dir().join(format!("rfa-prev-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&d);
        std::fs::create_dir_all(&d).unwrap();
        let p = |n: &str| d.join(n).display().to_string();

        std::fs::write(p("a.txt"), "héllo wörld\nline two").unwrap();
        let t = read_text_preview(p("a.txt"), 1 << 20).unwrap();
        assert_eq!(t.text, "héllo wörld\nline two");
        assert!(!t.truncated && !t.binary);

        let mut u16: Vec<u8> = vec![0xFF, 0xFE];
        for c in "wide text".encode_utf16() {
            u16.extend(c.to_le_bytes());
        }
        std::fs::write(p("b.txt"), u16).unwrap();
        let t = read_text_preview(p("b.txt"), 1 << 20).unwrap();
        assert_eq!(t.text.trim_start_matches('\u{feff}'), "wide text");
        assert!(!t.binary);

        std::fs::write(p("c.bin"), [0u8, 1, 2, 0, 255, 0, 7]).unwrap();
        assert!(read_text_preview(p("c.bin"), 100).unwrap().binary);

        std::fs::write(p("big.txt"), "x".repeat(10_000)).unwrap();
        let t = read_text_preview(p("big.txt"), 100).unwrap();
        assert!(t.truncated && t.text.len() == 100 && t.size == 10_000);

        std::fs::write(p("page.html"), "<html><body><h1>Title</h1><p>Hello</p><script>x()</script></body></html>").unwrap();
        assert_eq!(document_kind(p("page.html")).as_deref(), Some("Web page"));
        let doc = read_document(p("page.html")).unwrap();
        assert!(doc.is_html && doc.text.contains("Hello") && !doc.text.contains("x()"), "{}", doc.text);
        assert!(document_kind(p("a.txt")).is_none());
        assert!(read_document(p("a.txt")).is_err());
        let _ = std::fs::remove_dir_all(&d);
    }
}
