//! Reads the colours out of the themes made for other Telegram apps: .attheme of Android and the palette of the
//! desktop. What to do with the colours is decided in the app.

use std::collections::BTreeMap;

pub struct Theme {
    pub colors: BTreeMap<String, u32>,
    /// Where the picture for the chat background starts and ends in the file.
    pub picture: Option<(usize, usize)>,
}

fn hex(text: &str) -> Option<u32> {
    let digits = text.strip_prefix('#')?;
    if !digits.bytes().all(|byte| byte.is_ascii_hexdigit()) {
        return None;
    }
    let number = u32::from_str_radix(digits, 16).ok()?;
    match digits.len() {
        3 => {
            let (r, g, b) = (number >> 8 & 15, number >> 4 & 15, number & 15);
            Some(0xFF00_0000 | (r * 17) << 16 | (g * 17) << 8 | b * 17)
        }
        6 => Some(0xFF00_0000 | number),
        8 => Some(number),
        _ => None,
    }
}

/// Android writes a colour as a signed number or as #AARRGGBB.
fn android(text: &str) -> Option<u32> {
    hex(text).or_else(|| text.parse::<i64>().ok().filter(|n| (-(1i64 << 31)..1i64 << 32).contains(n)).map(|n| n as u32))
}

/// The desktop writes #RRGGBBAA.
fn desktop(text: &str) -> Option<u32> {
    let color = hex(text)?;
    Some(if text.len() == 9 { color.rotate_right(8) } else { color })
}

fn find(data: &[u8], what: &[u8], from: usize) -> Option<usize> {
    data.get(from..)?.windows(what.len()).position(|part| part == what).map(|at| at + from)
}

pub fn read(data: &[u8]) -> Option<Theme> {
    let start = if data.starts_with(b"WPS\n") { Some(0) } else { find(data, b"\nWPS\n", 0).map(|at| at + 1) };
    let picture = start.and_then(|at| {
        let from = at + 4;
        // The last mark: the bytes of the picture can contain the same letters.
        let till = data.windows(4).rposition(|part| part == b"\nWPE").filter(|till| *till > from)?;
        Some((from, till))
    });
    let text = String::from_utf8_lossy(&data[..start.unwrap_or(data.len())]);

    let mut colors = BTreeMap::new();
    let mut links = Vec::new();
    for line in text.lines() {
        let line = line.split("//").next().unwrap_or("").trim();
        if let Some((name, value)) = line.split_once(':').filter(|(name, _)| !name.contains('=')) {
            let (name, value) = (name.trim(), value.trim().trim_end_matches(';').trim());
            match desktop(value) {
                Some(color) => drop(colors.insert(name.to_owned(), color)),
                None if !value.is_empty() => links.push((name.to_owned(), value.to_owned())),
                None => {}
            }
        } else if let Some((name, value)) = line.split_once('=') {
            if let Some(color) = android(value.trim()) {
                colors.insert(name.trim().to_owned(), color);
            }
        }
    }
    // On the desktop a colour can be named after another one, which itself can be a name.
    for _ in 0..8 {
        let before = links.len();
        links.retain(|(name, value)| match colors.get(value).copied() {
            Some(color) => {
                colors.insert(name.clone(), color);
                false
            }
            None => true,
        });
        if links.len() == before {
            break;
        }
    }
    (!colors.is_empty()).then_some(Theme { colors, picture })
}

/// One line for each colour, and the place of the picture in the first one.
pub fn text(theme: &Theme) -> String {
    let (from, till) = theme.picture.unwrap_or((0, 0));
    let mut result = format!("{from} {till}");
    for (name, color) in &theme.colors {
        if name.bytes().all(|byte| byte.is_ascii_alphanumeric() || byte == b'_') {
            result.push_str(&format!("\n{name} {}", *color as i32));
        }
    }
    result
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn android_theme_with_a_picture() {
        let mut file = b"windowBackgroundWhite=-15066598\nchat_outBubble=#ff102030\nbroken=abc\n\nWPS\n".to_vec();
        let from = file.len();
        file.extend_from_slice(b"\xFF\xD8 \nWPE inside \xFF\xD9");
        let till = file.len();
        file.extend_from_slice(b"\nWPE\n");
        let theme = read(&file).unwrap();
        assert_eq!(theme.colors["windowBackgroundWhite"], (-15066598i32) as u32);
        assert_eq!(theme.colors["chat_outBubble"], 0xFF10_2030);
        assert!(!theme.colors.contains_key("broken"));
        assert_eq!(theme.picture, Some((from, till)));
        assert!(text(&theme).starts_with(&format!("{from} {till}\n")));
    }

    #[test]
    fn desktop_palette_with_names() {
        let theme = read(b"// comment\nwindowBg: #112233;\nactive: windowBg; // same\nthird: active;\nmsg: #11223380;\nloop: loop;\n").unwrap();
        assert_eq!(theme.colors["windowBg"], 0xFF11_2233);
        assert_eq!(theme.colors["third"], 0xFF11_2233);
        assert_eq!(theme.colors["msg"], 0x8011_2233);
        assert!(!theme.colors.contains_key("loop"));
        assert_eq!(theme.picture, None);
    }

    #[test]
    fn garbage_is_refused() {
        assert!(read(b"").is_none());
        assert!(read(&[0xFF; 300]).is_none());
        assert!(read("просто текст".as_bytes()).is_none());
        assert!(read(b"WPS\n").is_none());
        assert!(read(b"a=1\nWPS\n").unwrap().picture.is_none());
    }
}
