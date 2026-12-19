//! Study PDF glyph locators. Indices are in the bounded, pinned PDFium extraction stream.
//! The exact selected text is retained in the source locator to detect extraction drift.
use super::columns::{confine_to_columns, glyph_selected};
use super::span::{line_span_impl, selection_from_glyphs};
use super::*;

const MAX_GLYPHS: usize = 65_536;
const MAX_TEXT: usize = 4096;
const PREFIX: &str = "pdf-glyph-v1:";

fn eligible(glyph: &CharBox) -> bool {
    !glyph.ch.is_whitespace() && glyph.rect.x1 > glyph.rect.x0 && glyph.rect.y1 > glyph.rect.y0
}

fn slice_selection(chars: &[CharBox], first: usize, last: usize) -> Option<TextSelection> {
    if last < first
        || chars.len() > MAX_GLYPHS
        || chars.iter().any(|g| {
            ![g.rect.x0, g.rect.y0, g.rect.x1, g.rect.y1]
                .iter()
                .all(|v| v.is_finite())
        })
    {
        return None;
    }
    let slice = chars.get(first..=last)?;
    if !eligible(slice.first()?) || !eligible(slice.last()?) {
        return None;
    }
    let selection = selection_from_glyphs(
        slice
            .iter()
            .filter(|g| g.rect.x1 > g.rect.x0 && g.rect.y1 > g.rect.y0)
            .collect(),
    );
    (!selection.text.is_empty()
        && selection.text.len() <= MAX_TEXT
        && !selection.text.contains('\0'))
    .then_some(selection)
}

pub(crate) fn capture_fixed_range(
    chars: &[CharBox],
    page: usize,
    rect: NormRect,
    line_span: bool,
) -> Option<String> {
    if chars.len() > MAX_GLYPHS
        || page > i32::MAX as usize
        || chars.iter().any(|g| {
            ![g.rect.x0, g.rect.y0, g.rect.x1, g.rect.y1]
                .iter()
                .all(|v| v.is_finite())
        })
    {
        return None;
    }
    let start = (rect.x0, rect.y0);
    let end = (rect.x1, rect.y1);
    let selection = if line_span {
        text_line_span(chars, start, end)
    } else {
        text_in_rect(chars, rect)
    };
    if selection.text.is_empty() || selection.text.len() > MAX_TEXT {
        return None;
    }
    // Tag a temporary copy only. The original glyphs retain their PDF-specific wrap semantics.
    let mut tagged = chars.to_vec();
    for (i, glyph) in tagged.iter_mut().enumerate() {
        glyph.anchor = Some(TextAnchor {
            block: 0,
            char_offset: i,
        });
    }
    let mut indices = Vec::new();
    if line_span {
        line_span_impl(&tagged, start, end, |g| {
            if eligible(g) {
                indices.extend(g.anchor.map(|anchor| anchor.char_offset));
            }
        });
    } else {
        for glyph in confine_to_columns(&tagged, rect.x0, rect.y0, rect.x1, rect.y1) {
            if eligible(&glyph) && glyph_selected(&rect, &glyph.rect) {
                indices.push(glyph.anchor?.char_offset);
            }
        }
    }
    let first = *indices.first()?;
    let last = *indices.last()?;
    // Refuse discontiguous columns, reverse order, invisible endpoints or widened selections.
    if !indices
        .iter()
        .copied()
        .eq((first..=last).filter(|&i| eligible(&chars[i])))
    {
        return None;
    }
    let restored = slice_selection(chars, first, last)?;
    if restored.text != selection.text {
        return None;
    }
    Some(format!("{PREFIX}{page}:{first}:{last}:{}", restored.text))
}

pub(crate) fn restore_fixed_range(
    chars: &[CharBox],
    locator: &str,
) -> Option<(usize, TextSelection)> {
    if locator.len() > 8192 {
        return None;
    }
    let mut fields = locator.strip_prefix(PREFIX)?.splitn(4, ':');
    let page: usize = fields.next()?.parse().ok()?;
    let first: usize = fields.next()?.parse().ok()?;
    let last: usize = fields.next()?.parse().ok()?;
    let expected = fields.next()?;
    let restored = slice_selection(chars, first, last)?;
    (restored.text == expected).then_some((page, restored))
}

#[cfg(test)]
mod tests {
    use super::*;
    fn chars() -> Vec<CharBox> {
        "ab cd"
            .chars()
            .enumerate()
            .map(|(i, ch)| CharBox {
                ch,
                rect: NormRect {
                    x0: i as f32 * 0.1,
                    y0: 0.1,
                    x1: i as f32 * 0.1 + 0.09,
                    y1: 0.2,
                },
                anchor: None,
                wrap: None,
            })
            .collect()
    }
    #[test]
    fn study_fixed_glyph_range_round_trip() {
        let glyphs = chars();
        let rect = NormRect {
            x0: 0.0,
            y0: 0.09,
            x1: 0.2,
            y1: 0.21,
        };
        let locator = capture_fixed_range(&glyphs, 3, rect, false).unwrap();
        let (page, restored) = restore_fixed_range(&glyphs, &locator).unwrap();
        assert_eq!(page, 3);
        assert_eq!(restored.text, "ab");
        assert_eq!(restored.boxes, text_in_rect(&glyphs, rect).boxes);
    }
    #[test]
    fn study_fixed_glyph_range_rejects_drift_and_invalid_indices() {
        let glyphs = chars();
        for locator in [
            "pdf-glyph-v1:0:0:1:ac",
            "pdf-glyph-v1:0:3:1:cd",
            "pdf-glyph-v1:0:0:999:ab",
            "pdf-glyph-v2:0:0:1:ab",
        ] {
            assert!(restore_fixed_range(&glyphs, locator).is_none());
        }
    }
}
