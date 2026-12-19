//! Study font backend: owned immutable bytes, Fontations parsing/metrics/outlines and tiny-skia
//! rasterization. Keep the reader's historical pixel-height metric convention (not em size).
use skrifa::{
    instance::{LocationRef, Size},
    outline::{DrawSettings, OutlinePen},
    string::StringId,
    FontRef, MetadataProvider, Tag,
};
use tiny_skia::{FillRule, Paint, PathBuilder, Pixmap, Transform};

#[derive(Clone, Copy)]
pub(super) struct GlyphId(pub u32);

pub(super) struct FontVec {
    bytes: Vec<u8>,
    index: u32,
    ascent: f32,
    height: f32,
    units_per_em: f32,
}

impl FontVec {
    pub(super) fn try_from_vec(bytes: Vec<u8>) -> Result<Self, ()> {
        Self::try_from_vec_and_index(bytes, 0)
    }

    pub(super) fn try_from_vec_and_index(bytes: Vec<u8>, index: u32) -> Result<Self, ()> {
        let font = FontRef::from_index(&bytes, index).map_err(|_| ())?;
        let m = font.metrics(Size::unscaled(), LocationRef::default());
        let height = m.ascent - m.descent;
        if m.units_per_em == 0
            || m.glyph_count == 0
            || !height.is_finite()
            || height <= 0.0
            || font.outline_glyphs().format().is_none()
        {
            return Err(());
        }
        Ok(Self {
            ascent: m.ascent,
            height,
            units_per_em: f32::from(m.units_per_em),
            bytes,
            index,
        })
    }

    fn font(&self) -> Option<FontRef<'_>> {
        FontRef::from_index(&self.bytes, self.index).ok()
    }

    pub(super) fn glyph_id(&self, ch: char) -> GlyphId {
        GlyphId(
            self.font()
                .and_then(|f| f.charmap().map(ch))
                .map_or(0, |id| id.to_u32()),
        )
    }

    pub(super) fn as_scaled(&self, size_px: f32) -> Scaled<'_> {
        let factor = if size_px.is_finite() && size_px > 0.0 {
            size_px / self.height
        } else {
            0.0
        };
        Scaled { face: self, factor }
    }

    pub(super) fn outline_glyph(
        &self,
        id: GlyphId,
        size_px: f32,
        x: f32,
        baseline: f32,
    ) -> Option<RasterizedGlyph> {
        if !x.is_finite() || !baseline.is_finite() {
            return None;
        }
        let ppem = self.as_scaled(size_px).factor * self.units_per_em;
        if !ppem.is_finite() || !(0.0..=2048.0).contains(&ppem) || ppem == 0.0 {
            return None;
        }
        let font = self.font()?;
        let outlines = font.outline_glyphs();
        let outline = outlines.get(skrifa::GlyphId::new(id.0))?;
        let mut pen = RasterPen {
            path: PathBuilder::new(),
            segments: 0,
            rejected: false,
        };
        outline
            .draw(
                DrawSettings::unhinted(Size::new(ppem), LocationRef::default()),
                &mut pen,
            )
            .ok()?;
        if pen.rejected {
            return None;
        }
        let path = pen.path.finish()?;
        let bounds = path.bounds();
        let left = (x + bounds.left()).floor();
        let top = (baseline + bounds.top()).floor();
        let width = (x + bounds.right()).ceil() - left;
        let height = (baseline + bounds.bottom()).ceil() - top;
        // Reject extreme malformed outlines before allocating per-glyph pixel storage.
        if !left.is_finite()
            || !top.is_finite()
            || left.abs() > 1_000_000.0
            || top.abs() > 1_000_000.0
            || !(1.0..=2048.0).contains(&width)
            || !(1.0..=2048.0).contains(&height)
        {
            return None;
        }
        let mut pixmap = Pixmap::new(width as u32, height as u32)?;
        let mut paint = Paint::default();
        paint.set_color_rgba8(0, 0, 0, 255);
        paint.anti_alias = true;
        pixmap.fill_path(
            &path,
            &paint,
            FillRule::Winding,
            Transform::from_translate(x - left, baseline - top),
            None,
        );
        Some(RasterizedGlyph {
            x: left as i32,
            y: top as i32,
            pixmap,
        })
    }
}

pub(super) struct Scaled<'a> {
    face: &'a FontVec,
    factor: f32,
}

impl Scaled<'_> {
    pub(super) fn ascent(&self) -> f32 {
        self.face.ascent * self.factor
    }

    pub(super) fn h_advance(&self, id: GlyphId) -> f32 {
        self.face
            .font()
            .and_then(|font| {
                font.glyph_metrics(Size::unscaled(), LocationRef::default())
                    .advance_width(skrifa::GlyphId::new(id.0))
            })
            .unwrap_or(0.0)
            * self.factor
    }

    pub(super) fn kern(&self, first: GlyphId, second: GlyphId) -> f32 {
        self.face
            .font()
            .and_then(|f| f.table_data(Tag::new(b"kern")))
            .and_then(|table| legacy_kern(table.as_bytes(), first.0, second.0))
            .unwrap_or(0.0)
            * self.factor
    }
}

fn u16_at(data: &[u8], at: usize) -> Option<u16> {
    Some(u16::from_be_bytes(
        data.get(at..at.checked_add(2)?)?.try_into().ok()?,
    ))
}

fn u32_at(data: &[u8], at: usize) -> Option<u32> {
    Some(u32::from_be_bytes(
        data.get(at..at.checked_add(4)?)?.try_into().ok()?,
    ))
}

/// Legacy horizontal format-0 pairs, in OpenType or Apple v1 tables. Fontations handles all
/// font/table directory parsing. This bounded pair lookup deliberately does not interpret
/// class-based/state-machine or GPOS shaping; those require separate compatibility qualification.
fn legacy_kern(data: &[u8], left: u32, right: u32) -> Option<f32> {
    if left > u16::MAX as u32 || right > u16::MAX as u32 {
        return None;
    }
    let apple = u32_at(data, 0)? == 0x0001_0000;
    let (count, mut at) = if apple {
        (usize::try_from(u32_at(data, 4)?).ok()?, 8usize)
    } else if u16_at(data, 0)? == 0 {
        (usize::from(u16_at(data, 2)?), 4usize)
    } else {
        return None;
    };
    let header = if apple { 8 } else { 6 };
    if count > data.len().saturating_sub(at) / header {
        return None;
    }
    let target = (left << 16) | right;
    let mut adjustment = 0.0;
    for _ in 0..count {
        let (length, coverage) = if apple {
            (
                usize::try_from(u32_at(data, at)?).ok()?,
                u16_at(data, at + 4)?,
            )
        } else {
            (usize::from(u16_at(data, at + 2)?), u16_at(data, at + 4)?)
        };
        if length < header {
            return None;
        }
        let end = at.checked_add(length)?;
        let sub = data.get(at + header..end)?;
        at = end;
        let horizontal_pair = if apple {
            coverage == 0 // horizontal, non-cross-stream, non-variation, format 0
        } else {
            coverage >> 8 == 0 && coverage & 7 == 1
        };
        if !horizontal_pair {
            continue;
        }
        let n = usize::from(u16_at(sub, 0)?);
        let pairs = sub.get(8..8usize.checked_add(n.checked_mul(6)?)?)?;
        let (mut lo, mut hi) = (0, n);
        while lo < hi {
            let mid = lo + (hi - lo) / 2;
            let key = u32_at(pairs, mid * 6)?;
            if key < target {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        if lo < n && u32_at(pairs, lo * 6)? == target {
            let value = u16_at(pairs, lo * 6 + 4)? as i16 as f32;
            if !apple && coverage & 8 != 0 {
                adjustment = value;
            } else {
                adjustment += value;
            }
        }
    }
    Some(adjustment)
}

pub(super) fn family_and_style(bytes: &[u8], fallback: &str) -> (String, bool, bool) {
    let Ok(font) = FontRef::from_index(bytes, 0) else {
        return (fallback.to_string(), false, false);
    };
    let named = |id| {
        font.localized_strings(id)
            .english_or_first()
            .map(|name| name.chars().collect::<String>().trim().to_string())
            .filter(|name| !name.is_empty())
    };
    let name = named(StringId::TYPOGRAPHIC_FAMILY_NAME)
        .or_else(|| named(StringId::FAMILY_NAME))
        .unwrap_or_else(|| fallback.to_string());
    // Read the validated SFNT tables at the standardized selection-flag offsets.
    let os2 = font.table_data(Tag::new(b"OS/2"));
    let head = font.table_data(Tag::new(b"head"));
    let style = os2.and_then(|d| u16_at(d.as_bytes(), 62));
    let mac = head.and_then(|d| u16_at(d.as_bytes(), 44)).unwrap_or(0);
    let (bold, italic) = style.map_or((mac & 1 != 0, mac & 2 != 0), |s| {
        (s & (1 << 5) != 0, s & 1 != 0)
    });
    (name, bold, italic)
}

struct RasterPen {
    path: PathBuilder,
    segments: usize,
    rejected: bool,
}
impl RasterPen {
    fn accept(&mut self, values: &[f32]) -> bool {
        self.segments += 1;
        self.rejected |= self.segments > 100_000
            || values
                .iter()
                .any(|v| !v.is_finite() || v.abs() > 1_000_000.0);
        !self.rejected
    }
}
impl OutlinePen for RasterPen {
    fn move_to(&mut self, x: f32, y: f32) {
        if self.accept(&[x, y]) {
            self.path.move_to(x, -y);
        }
    }
    fn line_to(&mut self, x: f32, y: f32) {
        if self.accept(&[x, y]) {
            self.path.line_to(x, -y);
        }
    }
    fn quad_to(&mut self, cx: f32, cy: f32, x: f32, y: f32) {
        if self.accept(&[cx, cy, x, y]) {
            self.path.quad_to(cx, -cy, x, -y);
        }
    }
    fn curve_to(&mut self, cx: f32, cy: f32, dx: f32, dy: f32, x: f32, y: f32) {
        if self.accept(&[cx, cy, dx, dy, x, y]) {
            self.path.cubic_to(cx, -cy, dx, -dy, x, -y);
        }
    }
    fn close(&mut self) {
        if self.accept(&[]) {
            self.path.close();
        }
    }
}

pub(super) struct RasterizedGlyph {
    pub(super) x: i32,
    pub(super) y: i32,
    pixmap: Pixmap,
}
impl RasterizedGlyph {
    pub(super) fn draw(&self, mut put: impl FnMut(u32, u32, f32)) {
        let width = self.pixmap.width();
        for (i, pixel) in self.pixmap.pixels().iter().enumerate() {
            let a = pixel.alpha();
            if a != 0 {
                put(i as u32 % width, i as u32 / width, f32::from(a) / 255.0);
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn study_fontations_bounded_legacy_kerning() {
        let kern = [
            0, 0, 0, 1, 0, 0, 0, 20, 0, 1, 0, 1, 0, 0, 0, 0, 0, 0, 0, 3, 0, 4, 255, 236,
        ];
        assert_eq!(legacy_kern(&kern, 3, 4), Some(-20.0));
        assert_eq!(legacy_kern(&kern, 3, 5), Some(0.0));
        for end in 0..kern.len() {
            assert_eq!(legacy_kern(&kern[..end], 3, 4), None);
        }
    }

    #[test]
    fn study_fontations_raster_and_invalid_geometry() {
        let font = FontVec::try_from_vec(include_bytes!("../fonts/Spectral-Regular.ttf").to_vec())
            .unwrap();
        let glyph = font.glyph_id('A');
        assert_ne!(glyph.0, 0);
        assert!(font.as_scaled(18.0).h_advance(glyph) > 0.0);
        let bitmap = font.outline_glyph(glyph, 18.0, 0.25, 20.5).unwrap();
        let mut ink = 0;
        bitmap.draw(|_, _, coverage| {
            assert!((0.0..=1.0).contains(&coverage));
            ink += 1;
        });
        assert!(ink > 0);
        assert!(font.outline_glyph(glyph, f32::NAN, 0.0, 20.0).is_none());
        assert!(font.outline_glyph(glyph, 1.0e10, 0.0, 20.0).is_none());
        assert!(FontVec::try_from_vec(vec![0; 64]).is_err());
    }
}
