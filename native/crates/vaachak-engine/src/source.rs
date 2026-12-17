//! Adapter seam for future PDFium and native EPUB backends; no parser is linked in D01.
use crate::cache::{PageKey, PageSize};

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum DocumentFormat {
    Pdf,
    Epub,
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum RenderError {
    WrongEdition,
    InvalidPage,
    InvalidRaster,
    Canceled,
    Unsupported,
    BackendFailure,
}

pub struct Raster {
    pub size: PageSize,
    pub rgba: Box<[u8]>,
}

impl Raster {
    pub fn new(size: PageSize, rgba: Box<[u8]>) -> Result<Self, RenderError> {
        if size.rgba_bytes() != Some(rgba.len()) {
            return Err(RenderError::InvalidRaster);
        }
        Ok(Self { size, rgba })
    }
}

/// A worker-owned backend. Implementations must honor admission and allocation limits before
/// decoding, check cancellation between bounded operations, and never call Android/UI services.
/// `PageKey` must include the exact content edition and the full layout fingerprint.
pub trait PageSource {
    fn format(&self) -> DocumentFormat;
    fn page_count(&self) -> u32;
    fn render(&mut self, key: PageKey, canceled: &dyn Fn() -> bool) -> Result<Raster, RenderError>;
}

#[cfg(test)]
mod tests {
    use super::*;

    struct Fixture;

    impl PageSource for Fixture {
        fn format(&self) -> DocumentFormat { DocumentFormat::Pdf }
        fn page_count(&self) -> u32 { 1 }
        fn render(&mut self, key: PageKey, canceled: &dyn Fn() -> bool) -> Result<Raster, RenderError> {
            if canceled() { return Err(RenderError::Canceled); }
            if key.edition != [1; 32] { return Err(RenderError::WrongEdition); }
            if key.page >= self.page_count() { return Err(RenderError::InvalidPage); }
            Raster::new(PageSize::new(1, 1).unwrap(), vec![255; 4].into_boxed_slice())
        }
    }

    #[test]
    fn fixture_seam_and_raster_validation() {
        let mut source = Fixture;
        let key = PageKey { edition: [1; 32], layout: 1, page: 0 };
        assert_eq!(source.format(), DocumentFormat::Pdf);
        assert_eq!(source.render(key, &|| false).unwrap().rgba.as_ref(), &[255; 4]);
        assert!(matches!(source.render(key, &|| true), Err(RenderError::Canceled)));
        assert!(matches!(source.render(PageKey { page: 1, ..key }, &|| false), Err(RenderError::InvalidPage)));
        assert!(matches!(source.render(PageKey { edition: [2; 32], ..key }, &|| false), Err(RenderError::WrongEdition)));
        assert!(matches!(Raster::new(PageSize::new(1, 1).unwrap(), vec![0; 3].into_boxed_slice()), Err(RenderError::InvalidRaster)));
    }
}
