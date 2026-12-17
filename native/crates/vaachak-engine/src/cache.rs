//! Byte- and entry-bounded LRU for owned raster pages. No external buffer aliases.
use std::collections::VecDeque;

pub const MAX_PAGE_BYTES: usize = 16 * 1024 * 1024;
pub const MAX_DIMENSION: u32 = 4096;
pub const MAX_CACHE_BYTES: usize = 48 * 1024 * 1024;
pub const MAX_CACHE_ENTRIES: usize = 8;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct PageKey {
    pub edition: [u8; 32],
    pub layout: u64,
    pub page: u32,
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct PageSize {
    width: u32,
    height: u32,
}

impl PageSize {
    pub fn new(width: u32, height: u32) -> Option<Self> {
        let size = Self { width, height };
        size.rgba_bytes().map(|_| size)
    }

    pub fn rgba_bytes(self) -> Option<usize> {
        if self.width == 0 || self.height == 0 || self.width > MAX_DIMENSION || self.height > MAX_DIMENSION {
            return None;
        }
        let bytes = (self.width as usize)
            .checked_mul(self.height as usize)?
            .checked_mul(4)?;
        (bytes <= MAX_PAGE_BYTES).then_some(bytes)
    }
}

#[derive(Debug, Eq, PartialEq)]
pub enum CacheError {
    InvalidBudget,
    InvalidRaster,
    TooLarge,
}

struct Entry {
    key: PageKey,
    raster: Box<[u8]>,
}

pub struct PageCache {
    entries: VecDeque<Entry>,
    used: usize,
    budget: usize,
    max_entries: usize,
}

impl PageCache {
    pub fn new(budget: usize, max_entries: usize) -> Result<Self, CacheError> {
        if budget == 0 || budget > MAX_CACHE_BYTES || max_entries == 0 || max_entries > MAX_CACHE_ENTRIES {
            return Err(CacheError::InvalidBudget);
        }
        Ok(Self { entries: VecDeque::new(), used: 0, budget, max_entries })
    }

    pub fn used_bytes(&self) -> usize {
        self.used
    }

    pub fn len(&self) -> usize {
        self.entries.len()
    }

    pub fn is_empty(&self) -> bool {
        self.entries.is_empty()
    }

    pub fn contains(&self, key: PageKey) -> bool {
        self.entries.iter().any(|entry| entry.key == key)
    }

    pub fn get(&mut self, key: PageKey) -> Option<&[u8]> {
        let position = self.entries.iter().position(|entry| entry.key == key)?;
        let entry = self.entries.remove(position)?;
        self.entries.push_back(entry);
        self.entries.back().map(|entry| entry.raster.as_ref())
    }

    pub fn insert(&mut self, key: PageKey, size: PageSize, raster: Box<[u8]>) -> Result<(), CacheError> {
        let bytes = raster.len();
        if size.rgba_bytes() != Some(bytes) {
            return Err(CacheError::InvalidRaster);
        }
        if bytes > self.budget {
            return Err(CacheError::TooLarge);
        }
        let position = self.entries.iter().position(|entry| entry.key == key);
        if let Some(old) = position.and_then(|index| self.entries.remove(index)) {
            self.used -= old.raster.len();
        }
        while self.used > self.budget - bytes || self.entries.len() >= self.max_entries {
            // A valid new raster always fits into an empty cache.
            let old = self.entries.pop_front().expect("cache accounting invariant");
            self.used -= old.raster.len();
        }
        self.used += bytes;
        self.entries.push_back(Entry { key, raster });
        Ok(())
    }

    /// Speculation may evict older pages, never the visible page or a higher-priority neighbor.
    pub fn insert_prefetch(
        &mut self,
        key: PageKey,
        size: PageSize,
        raster: Box<[u8]>,
        protected: &[PageKey],
    ) -> Result<(), CacheError> {
        let bytes = raster.len();
        if size.rgba_bytes() != Some(bytes) {
            return Err(CacheError::InvalidRaster);
        }
        if self.contains(key) {
            return Ok(());
        }
        let protected_entries = self.entries.iter().filter(|entry| protected.contains(&entry.key));
        let protected_bytes: usize = protected_entries.clone().map(|entry| entry.raster.len()).sum();
        if bytes > self.budget || protected_bytes > self.budget - bytes || protected_entries.count() >= self.max_entries {
            return Err(CacheError::TooLarge);
        }
        while self.used > self.budget - bytes || self.entries.len() >= self.max_entries {
            let position = self.entries.iter().position(|entry| !protected.contains(&entry.key));
            let old = position.and_then(|index| self.entries.remove(index)).expect("prefetch accounting invariant");
            self.used -= old.raster.len();
        }
        self.insert(key, size, raster)
    }

    pub fn clear(&mut self) {
        self.entries.clear();
        self.used = 0;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn key(page: u32) -> PageKey {
        PageKey { edition: [7; 32], layout: 1, page }
    }

    fn add(cache: &mut PageCache, page: u32, byte: u8) {
        cache.insert(key(page), PageSize::new(1, 1).unwrap(), vec![byte; 4].into_boxed_slice()).unwrap();
    }

    #[test]
    fn dimensions_and_budget() {
        assert_eq!(PageSize::new(1404, 1872).unwrap().rgba_bytes(), Some(10_513_152));
        assert!(PageSize::new(4096, 4096).is_none());
        assert!(PageSize::new(0, 4).is_none());
        assert!(PageSize::new(u32::MAX, 1).is_none());
        assert!(PageCache::new(0, 1).is_err());
        assert!(PageCache::new(MAX_CACHE_BYTES + 1, 1).is_err());
        assert!(PageCache::new(4, 0).is_err());
        assert!(PageCache::new(4, MAX_CACHE_ENTRIES + 1).is_err());
    }

    #[test]
    fn lru_replacement_and_clear() {
        let mut cache = PageCache::new(8, 2).unwrap();
        add(&mut cache, 1, 11);
        add(&mut cache, 2, 22);
        assert_eq!(cache.get(key(1)), Some(&[11; 4][..]));
        add(&mut cache, 3, 33);
        assert!(!cache.contains(key(2)));
        add(&mut cache, 1, 44);
        assert_eq!(cache.get(key(1)), Some(&[44; 4][..]));
        assert_eq!(cache.len(), 2);
        assert_eq!(cache.used_bytes(), 8);
        cache.clear();
        assert!(cache.is_empty());
        assert_eq!(cache.used_bytes(), 0);
    }

    #[test]
    fn entry_budget_and_edition_isolation() {
        let mut cache = PageCache::new(20, 1).unwrap();
        add(&mut cache, 1, 1);
        let different = PageKey { edition: [8; 32], ..key(1) };
        assert!(cache.get(different).is_none());
        assert!(!cache.contains(PageKey { layout: 2, ..key(1) }));
        add(&mut cache, 2, 2);
        assert_eq!(cache.len(), 1);
        assert!(!cache.contains(key(1)));
    }

    #[test]
    fn prefetch_protects_visible_page() {
        let mut cache = PageCache::new(4, 1).unwrap();
        add(&mut cache, 1, 1);
        assert_eq!(cache.insert_prefetch(key(2), PageSize::new(1, 1).unwrap(), vec![0; 4].into_boxed_slice(), &[key(1)]), Err(CacheError::TooLarge));
        assert!(cache.contains(key(1)));
    }

    #[test]
    fn prefetch_evicts_only_unprotected_pages() {
        let mut cache = PageCache::new(8, 2).unwrap();
        add(&mut cache, 1, 1);
        add(&mut cache, 2, 2);
        assert!(cache.insert_prefetch(key(3), PageSize::new(1, 1).unwrap(), vec![3; 4].into_boxed_slice(), &[key(1)]).is_ok());
        assert!(cache.contains(key(1)));
        assert!(!cache.contains(key(2)));
        assert!(cache.contains(key(3)));
        assert_eq!(cache.used_bytes(), 8);
    }

    #[test]
    fn invalid_insert_does_not_evict() {
        let mut cache = PageCache::new(4, 1).unwrap();
        add(&mut cache, 1, 1);
        let size = PageSize::new(1, 1).unwrap();
        assert_eq!(cache.insert(key(1), size, vec![2; 3].into_boxed_slice()), Err(CacheError::InvalidRaster));
        assert_eq!(cache.insert(key(2), PageSize::new(2, 1).unwrap(), vec![2; 8].into_boxed_slice()), Err(CacheError::TooLarge));
        assert_eq!(cache.get(key(1)), Some(&[1; 4][..]));
    }
}
