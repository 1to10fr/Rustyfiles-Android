//! Word 97–2003 files (`.doc`, `.dot`): the text and the tables, which is what [MS-DOC] keeps in plain sight.
//! A `.doc` is a compound file (a small file system in a file); the text is in its `WordDocument` stream, in
//! pieces that a piece table in the `0Table` or `1Table` stream lists. Fonts, bold, headings and pictures are
//! kept apart from the text in structures this does not read, so they are not shown; the text, the paragraphs,
//! the line and page breaks and the tables are.

use std::io::Read;
use std::path::Path;

use anyhow::{bail, Context, Result};

use super::docs;

const MAX_TEXT: usize = 4 << 20;

pub fn is_word97(ext: &str, head: &[u8]) -> bool {
    matches!(ext, "doc" | "dot") && head.starts_with(&[0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1])
}

fn u16le(b: &[u8], o: usize) -> Option<u16> {
    Some(u16::from_le_bytes(b.get(o..o + 2)?.try_into().ok()?))
}

fn u32le(b: &[u8], o: usize) -> Option<u32> {
    Some(u32::from_le_bytes(b.get(o..o + 4)?.try_into().ok()?))
}

pub fn read(path: &Path) -> Result<String> {
    let file = std::fs::File::open(path)?;
    let mut comp = cfb::CompoundFile::open(file).context(crate::tr::tr("Belge okunamadı"))?;
    let mut word = Vec::new();
    comp.open_stream("/WordDocument").context(crate::tr::tr("Belgede metin bulunamadı"))?.take(256 << 20).read_to_end(&mut word)?;
    // which table stream the file uses is a bit of its header
    let name = if u16le(&word, 0x0A).is_some_and(|f| f & 0x0200 != 0) { "/1Table" } else { "/0Table" };
    let mut table = Vec::new();
    comp.open_stream(name).context(crate::tr::tr("Belgede metin bulunamadı"))?.take(256 << 20).read_to_end(&mut table)?;
    let text = extract_text(&word, &table)?;
    Ok(to_markdown(&text))
}

/// The main text of the document, as Word keeps it (with its control characters).
pub fn extract_text(word: &[u8], table: &[u8]) -> Result<String> {
    if u16le(word, 0) != Some(0xA5EC) {
        bail!("not a Word document");
    }
    let nfib = u16le(word, 2).unwrap_or(0);
    if nfib < 0x00C1 {
        bail!("a Word 6 or 95 file");
    }
    let flags = u16le(word, 0x0A).context("short header")?;
    if flags & 0x0100 != 0 {
        bail!("{}", crate::tr::tr("Belge parola korumalı"));
    }
    let ccp_text = u32le(word, 0x4C).context("short header")? as usize;
    let fc_clx = u32le(word, 0x01A2).context("short header")? as usize;
    let lcb_clx = u32le(word, 0x01A6).context("short header")? as usize;
    let clx = table.get(fc_clx..fc_clx.checked_add(lcb_clx).context("bad table")?).context("bad table")?;

    // the CLX: a list of property modifiers to step over, then the piece table
    let mut pos = 0usize;
    let plc = loop {
        match *clx.get(pos).context("no piece table")? {
            0x01 => pos += 3 + u16le(clx, pos + 1).context("bad table")? as usize,
            0x02 => {
                let lcb = u32le(clx, pos + 1).context("bad table")? as usize;
                break clx.get(pos + 5..pos + 5 + lcb).context("bad table")?;
            }
            _ => bail!("no piece table"),
        }
    };
    let n = plc.len().saturating_sub(4) / 12;
    let mut out = String::new();
    let mut taken = 0usize;
    for i in 0..n {
        let (cp0, cp1) = (u32le(plc, i * 4).unwrap_or(0) as usize, u32le(plc, (i + 1) * 4).unwrap_or(0) as usize);
        if cp0 >= ccp_text || taken >= ccp_text || cp1 <= cp0 {
            break;
        }
        let len = cp1.min(ccp_text) - cp0;
        let pcd = (n + 1) * 4 + i * 8;
        let fc_raw = u32le(plc, pcd + 2).unwrap_or(0);
        let (compressed, fc) = (fc_raw & 0x4000_0000 != 0, (fc_raw & 0x3FFF_FFFF) as usize);
        let (bytes, enc) = if compressed {
            (word.get(fc / 2..fc / 2 + len), encoding_rs::WINDOWS_1252)
        } else {
            (word.get(fc..fc + 2 * len), encoding_rs::UTF_16LE)
        };
        let Some(bytes) = bytes else { continue };
        out.push_str(&enc.decode_without_bom_handling(bytes).0);
        taken += len;
        if out.len() > MAX_TEXT {
            break;
        }
    }
    if out.trim().is_empty() {
        bail!(crate::tr::tr("Belgede metin bulunamadı"));
    }
    Ok(out)
}

/// Word's control characters turned into paragraphs, line and page breaks and tables, written in the
/// Markdown the other documents here are written in.
pub fn to_markdown(text: &str) -> String {
    let chars: Vec<char> = text.chars().collect();
    let mut out = String::new();
    let mut fields: Vec<bool> = Vec::new(); // true while a field's instructions are being read (not shown)
    let mut buf = String::new();
    let mut row: Vec<String> = Vec::new();
    let mut rows: Vec<Vec<String>> = Vec::new();
    let mut after_mark = false;

    fn para(out: &mut String, buf: &mut String) {
        let t = std::mem::take(buf);
        let t = t.trim_matches(|c: char| c == ' ' || c == '\n');
        if !t.is_empty() {
            out.push_str(&docs::esc(t).replace('\n', "  \n"));
            out.push_str("\n\n");
        }
    }
    fn flush_table(out: &mut String, rows: &mut Vec<Vec<String>>, row: &mut Vec<String>) {
        if !row.is_empty() {
            rows.push(std::mem::take(row));
        }
        if !rows.is_empty() {
            out.push_str(&docs::table(rows));
            out.push('\n');
            rows.clear();
        }
    }

    for (i, &ch) in chars.iter().enumerate() {
        match ch {
            '\u{13}' => fields.push(true),
            '\u{14}' => {
                if let Some(f) = fields.last_mut() {
                    *f = false;
                }
            }
            '\u{15}' => {
                fields.pop();
            }
            _ if fields.iter().any(|&f| f) => {}
            '\u{7}' => {
                if after_mark {
                    // a cell mark right after a cell mark: the end of the row
                    rows.push(std::mem::take(&mut row));
                    after_mark = false;
                } else {
                    row.push(docs::cell(&std::mem::take(&mut buf)));
                    after_mark = true;
                }
                continue;
            }
            '\r' => {
                let in_cell = !row.is_empty() || !buf.is_empty() && !rows.is_empty() && {
                    // a table just ended or this is a paragraph inside its first cell: the next of the two marks says which
                    chars[i + 1..].iter().find(|&&c| c == '\u{7}' || c == '\r') == Some(&'\u{7}')
                };
                if !row.is_empty() || (in_cell && !rows.is_empty()) {
                    buf.push('\n');
                } else {
                    flush_table(&mut out, &mut rows, &mut row);
                    para(&mut out, &mut buf);
                }
            }
            '\u{B}' => buf.push('\n'),
            '\u{C}' => {
                flush_table(&mut out, &mut rows, &mut row);
                para(&mut out, &mut buf);
                out.push_str("---\n\n");
            }
            '\t' => buf.push('\t'),
            '\u{1E}' => buf.push('-'),
            c if (c as u32) < 0x20 || c == '\u{A0}' && false => {}
            c => buf.push(c),
        }
        after_mark = false;
    }
    flush_table(&mut out, &mut rows, &mut row);
    para(&mut out, &mut buf);
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    /// A minimal Word 97 file: a header with the fields this reads, a piece table of two pieces (the first
    /// compressed, one byte a letter; the second two bytes a letter) and the text.
    fn build(first: &str, second: &str) -> (Vec<u8>, Vec<u8>) {
        let a: Vec<u8> = first.chars().map(|c| c as u8).collect();
        let b: Vec<u8> = second.encode_utf16().flat_map(|u| u.to_le_bytes()).collect();
        let mut word = vec![0u8; 0x200];
        word[0..2].copy_from_slice(&0xA5ECu16.to_le_bytes());
        word[2..4].copy_from_slice(&0x00C1u16.to_le_bytes());
        let fc_a = word.len();
        word.extend(&a);
        let fc_b = word.len();
        word.extend(&b);
        let (la, lb) = (a.len() as u32, (b.len() / 2) as u32);
        word[0x4C..0x50].copy_from_slice(&(la + lb).to_le_bytes());

        let mut plc = Vec::new();
        for cp in [0, la, la + lb] {
            plc.extend(cp.to_le_bytes());
        }
        // pcd: flags(2) fc(4) prm(2); the first piece is compressed (bit 30, the byte offset doubled)
        plc.extend([0u8, 0]);
        plc.extend(((fc_a as u32 * 2) | 0x4000_0000).to_le_bytes());
        plc.extend([0u8, 0]);
        plc.extend([0u8, 0]);
        plc.extend((fc_b as u32).to_le_bytes());
        plc.extend([0u8, 0]);
        let mut clx = vec![0x01u8, 3, 0, 9, 9, 9]; // a property modifier to step over
        clx.push(0x02);
        clx.extend((plc.len() as u32).to_le_bytes());
        clx.extend(plc);
        let mut table = vec![0u8; 16];
        let fc_clx = table.len() as u32;
        table.extend(&clx);
        word[0x01A2..0x01A6].copy_from_slice(&fc_clx.to_le_bytes());
        word[0x01A6..0x01AA].copy_from_slice(&(clx.len() as u32).to_le_bytes());
        (word, table)
    }

    #[test]
    fn the_pieces_become_text_and_the_marks_paragraphs_and_a_table() {
        let (word, table) = build("Title\rHello", " world, caf\u{e9} *bold*\rName\u{7}Age\u{7}\u{7}Ann\u{7}30\u{7}\u{7}After the table\r");
        let text = extract_text(&word, &table).unwrap();
        assert!(text.starts_with("Title\rHello world, café"));
        let md = to_markdown(&text);
        assert!(md.starts_with("Title\n\nHello world, café \\*bold\\*\n\n"), "{md}");
        assert!(md.contains("| Name | Age |\n| --- | --- |\n| Ann | 30 |\n"), "{md}");
        assert!(md.trim_end().ends_with("After the table"), "{md}");
    }

    #[test]
    fn fields_keep_their_result_and_a_page_break_is_a_rule() {
        let md = to_markdown("See \u{13} HYPERLINK \"x\" \u{14}the site\u{15} now\rone\u{B}two\r\u{C}next\r");
        assert_eq!(md, "See the site now\n\none  \ntwo\n\n---\n\nnext\n\n");
    }

    #[test]
    fn a_wrong_file_is_refused() {
        let (mut word, table) = build("x", "y");
        assert!(extract_text(&word[..8], &table).is_err());
        word[0x0A] = 0x00;
        word[0x0B] = 0x01; // encrypted
        assert!(extract_text(&word, &table).is_err());
    }

    #[test]
    fn a_real_compound_file_is_read_end_to_end() {
        let d = std::env::temp_dir().join(format!("rfa-doc-{}", std::process::id()));
        std::fs::create_dir_all(&d).unwrap();
        let path = d.join("a.doc");
        let (word, table) = build("Dear reader,\rThis is a ", "legacy document.\r");
        {
            let f = std::fs::File::create(&path).unwrap();
            let mut c = cfb::CompoundFile::create(f).unwrap();
            for (n, data) in [("/WordDocument", &word), ("/0Table", &table)] {
                use std::io::Write;
                c.create_stream(n).unwrap().write_all(data).unwrap();
            }
            c.flush().unwrap();
        }
        let mut head = [0u8; 8];
        std::io::Read::read_exact(&mut std::fs::File::open(&path).unwrap(), &mut head).unwrap();
        assert!(is_word97("doc", &head));
        let md = read(&path).unwrap();
        assert_eq!(md, "Dear reader,\n\nThis is a legacy document.\n\n");
        let _ = std::fs::remove_dir_all(&d);
    }
}
