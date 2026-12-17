//! Generation-checked prefetch scheduling. The executor is supplied by the document adapter.
use crate::cache::{PageCache, PageKey, PageSize};

pub const MAX_PAGES: u32 = 100_000;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct Ticket {
    generation: u64,
    dispatch: u64,
    key: PageKey,
}

impl Ticket {
    pub fn key(self) -> PageKey {
        self.key
    }
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum ScheduleError {
    InvalidPage,
    Exhausted,
}

#[derive(Default)]
pub struct ReaderSchedule {
    generation: u64,
    current: Option<PageKey>,
    page_count: u32,
    in_flight: Option<Ticket>,
    dispatch: u64,
    attempted: Vec<PageKey>,
}

impl ReaderSchedule {
    /// One logical active workspace. A retired worker must stop before starting its successor.
    pub fn select(&mut self, key: PageKey, page_count: u32) -> Result<(), ScheduleError> {
        if page_count == 0 || page_count > MAX_PAGES || key.page >= page_count {
            return Err(ScheduleError::InvalidPage);
        }
        self.generation = self.generation.checked_add(1).ok_or(ScheduleError::Exhausted)?;
        self.current = Some(key);
        self.page_count = page_count;
        self.attempted.clear();
        // Keep the old ticket until its worker acknowledges completion/cancellation.
        Ok(())
    }

    pub fn next(&mut self, cache: &PageCache) -> Option<Ticket> {
        let current = self.current?;
        if self.in_flight.is_some() || (!cache.contains(current) && self.attempted.contains(&current)) {
            return None;
        }
        let next = current.page.checked_add(1).filter(|page| *page < self.page_count);
        let previous = current.page.checked_sub(1);
        let key = [Some(current.page), next, previous]
            .into_iter()
            .flatten()
            .map(|page| PageKey { page, ..current })
            .find(|key| !cache.contains(*key) && !self.attempted.contains(key))?;
        self.dispatch = self.dispatch.checked_add(1)?;
        let ticket = Ticket { generation: self.generation, dispatch: self.dispatch, key };
        self.attempted.push(key);
        self.in_flight = Some(ticket);
        Some(ticket)
    }

    pub fn is_current(&self, ticket: Ticket) -> bool {
        self.in_flight == Some(ticket) && self.current.is_some() && ticket.generation == self.generation
    }

    /// Call only after worker exit. Stale work never enters the active cache.
    pub fn complete(&mut self, ticket: Ticket, cache: &mut PageCache, size: PageSize, raster: Box<[u8]>) -> bool {
        let current = self.is_current(ticket);
        if self.in_flight == Some(ticket) {
            self.in_flight = None;
        }
        if !current {
            return false;
        }
        // Never evict the visible page just to prefetch a neighbor.
        let visible = self.current.expect("current ticket invariant");
        if visible == ticket.key {
            cache.insert(ticket.key, size, raster).is_ok()
        } else if ticket.key.page < visible.page && visible.page + 1 < self.page_count {
            let next = PageKey { page: visible.page + 1, ..visible };
            cache.insert_prefetch(ticket.key, size, raster, &[visible, next]).is_ok()
        } else {
            cache.insert_prefetch(ticket.key, size, raster, &[visible]).is_ok()
        }
    }

    pub fn canceled(&mut self, ticket: Ticket) {
        if self.in_flight == Some(ticket) {
            self.in_flight = None;
        }
    }

    pub fn close(&mut self) -> Result<(), ScheduleError> {
        self.generation = self.generation.checked_add(1).ok_or(ScheduleError::Exhausted)?;
        self.current = None;
        self.page_count = 0;
        self.attempted.clear();
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn key(page: u32) -> PageKey {
        PageKey { edition: [1; 32], layout: 1, page }
    }

    #[test]
    fn prioritizes_current_next_previous_and_one_worker() {
        let mut schedule = ReaderSchedule::default();
        let mut cache = PageCache::new(12, 3).unwrap();
        let size = PageSize::new(1, 1).unwrap();
        assert!(schedule.next(&cache).is_none());
        schedule.select(key(1), 3).unwrap();
        for expected in [1, 2, 0] {
            let ticket = schedule.next(&cache).unwrap();
            assert_eq!(ticket.key().page, expected);
            assert!(schedule.next(&cache).is_none());
            assert!(schedule.complete(ticket, &mut cache, size, vec![0; 4].into_boxed_slice()));
        }
        assert!(schedule.next(&cache).is_none());
    }

    #[test]
    fn switch_rejects_stale_completion_and_waits_for_worker() {
        let mut schedule = ReaderSchedule::default();
        let mut cache = PageCache::new(12, 3).unwrap();
        let size = PageSize::new(1, 1).unwrap();
        schedule.select(key(0), 2).unwrap();
        let old = schedule.next(&cache).unwrap();
        let new_key = PageKey { edition: [9; 32], layout: 2, page: 0 };
        schedule.select(new_key, 1).unwrap();
        assert!(!schedule.is_current(old));
        assert!(schedule.next(&cache).is_none());
        assert!(!schedule.complete(old, &mut cache, size, vec![0; 4].into_boxed_slice()));
        assert!(cache.is_empty());
        let new = schedule.next(&cache).unwrap();
        assert_eq!(new.key(), new_key);
        schedule.canceled(old); // a stale acknowledgment cannot cancel new work
        assert!(schedule.is_current(new));
        schedule.close().unwrap();
        assert!(!schedule.complete(new, &mut cache, size, vec![0; 4].into_boxed_slice()));
        assert!(schedule.next(&cache).is_none());
    }

    #[test]
    fn small_cache_does_not_thrash_or_evict_current() {
        let mut schedule = ReaderSchedule::default();
        let mut cache = PageCache::new(4, 1).unwrap();
        let size = PageSize::new(1, 1).unwrap();
        schedule.select(key(0), 2).unwrap();
        let current = schedule.next(&cache).unwrap();
        assert!(schedule.complete(current, &mut cache, size, vec![0; 4].into_boxed_slice()));
        let ahead = schedule.next(&cache).unwrap();
        assert!(!schedule.complete(ahead, &mut cache, size, vec![0; 4].into_boxed_slice()));
        assert!(cache.contains(key(0)));
        assert!(schedule.next(&cache).is_none());
    }

    #[test]
    fn next_page_remains_prefetched_when_cache_is_full() {
        let mut schedule = ReaderSchedule::default();
        let mut cache = PageCache::new(8, 2).unwrap();
        let size = PageSize::new(1, 1).unwrap();
        for visible in 0..3 {
            schedule.select(key(visible), 4).unwrap();
            while let Some(ticket) = schedule.next(&cache) {
                schedule.complete(ticket, &mut cache, size, vec![0; 4].into_boxed_slice());
            }
            assert!(cache.contains(key(visible)));
            assert!(cache.contains(key(visible + 1)));
            assert_eq!(cache.len(), 2);
        }
    }

    #[test]
    fn invalid_selection_and_retry() {
        let mut schedule = ReaderSchedule::default();
        let cache = PageCache::new(4, 1).unwrap();
        assert_eq!(schedule.select(key(1), 1), Err(ScheduleError::InvalidPage));
        assert_eq!(schedule.select(key(0), MAX_PAGES + 1), Err(ScheduleError::InvalidPage));
        schedule.select(key(0), 1).unwrap();
        let ticket = schedule.next(&cache).unwrap();
        schedule.canceled(ticket);
        assert!(schedule.next(&cache).is_none());
        schedule.select(key(0), 1).unwrap();
        let retry = schedule.next(&cache).unwrap();
        schedule.canceled(ticket);
        assert!(schedule.is_current(retry));
    }
}
