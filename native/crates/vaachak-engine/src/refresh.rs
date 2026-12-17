//! Vendor-neutral policy. Full refresh is never requested while a stroke is active.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Intent {
    None,
    Full,
}

pub struct RefreshPolicy {
    interval: u8,
    turns: u8,
    writing: bool,
    pending: bool,
}

impl RefreshPolicy {
    pub fn new(interval: u8) -> Option<Self> {
        (1..=10).contains(&interval).then_some(Self { interval, turns: 0, writing: false, pending: false })
    }

    pub fn begin_ink(&mut self) {
        self.writing = true;
    }

    pub fn page_turn(&mut self) -> Intent {
        self.turns = self.turns.saturating_add(1);
        self.pending |= self.turns >= self.interval;
        self.drain()
    }

    pub fn manual(&mut self) -> Intent {
        self.pending = true;
        self.drain()
    }

    pub fn end_ink(&mut self) -> Intent {
        self.writing = false;
        self.drain()
    }

    fn drain(&mut self) -> Intent {
        if self.pending && !self.writing {
            self.pending = false;
            self.turns = 0;
            Intent::Full
        } else {
            Intent::None
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cadence_and_deferred_manual_request() {
        assert!(RefreshPolicy::new(0).is_none());
        assert!(RefreshPolicy::new(11).is_none());
        let mut policy = RefreshPolicy::new(3).unwrap();
        assert_eq!(policy.page_turn(), Intent::None);
        assert_eq!(policy.page_turn(), Intent::None);
        policy.begin_ink();
        assert_eq!(policy.page_turn(), Intent::None);
        assert_eq!(policy.manual(), Intent::None);
        assert_eq!(policy.end_ink(), Intent::Full);
        assert_eq!(policy.end_ink(), Intent::None);
        assert_eq!(policy.page_turn(), Intent::None);
        assert_eq!(policy.manual(), Intent::Full);
    }

    #[test]
    fn saturated_turn_count_never_flashes_while_writing() {
        let mut policy = RefreshPolicy::new(1).unwrap();
        policy.begin_ink();
        for _ in 0..300 {
            assert_eq!(policy.page_turn(), Intent::None);
        }
        assert_eq!(policy.end_ink(), Intent::Full);
        assert_eq!(policy.page_turn(), Intent::Full);
    }
}
