//! Opaque process-unique tokens for engine-thread-owned objects. No raw pointer handles.
use crate::error::{CoreError, CoreResult};
use std::cell::RefCell;
use std::collections::HashMap;
use std::rc::Rc;
use std::sync::atomic::{AtomicI64, Ordering};

static NEXT: AtomicI64 = AtomicI64::new(1);
const MAX_HANDLES: usize = 32;

pub(crate) struct HandleTable<T> {
    values: HashMap<i64, Rc<RefCell<T>>>,
}

impl<T> HandleTable<T> {
    pub(crate) fn new() -> Self {
        Self {
            values: HashMap::new(),
        }
    }

    pub(crate) fn insert(&mut self, value: T) -> CoreResult<i64> {
        if self.values.len() >= MAX_HANDLES {
            return Err(CoreError::InvalidArgument("native handle capacity".into()));
        }
        let token = NEXT
            .fetch_update(Ordering::Relaxed, Ordering::Relaxed, |v| v.checked_add(1))
            .map_err(|_| CoreError::InvalidArgument("native handle exhaustion".into()))?;
        self.values.insert(token, Rc::new(RefCell::new(value)));
        Ok(token)
    }

    pub(crate) fn get(&self, token: i64) -> CoreResult<Rc<RefCell<T>>> {
        self.values.get(&token).cloned().ok_or_else(|| {
            CoreError::InvalidArgument("unknown or foreign-thread native handle".into())
        })
    }

    pub(crate) fn close(&mut self, token: i64) -> CoreResult<()> {
        // A reentrant close must not invalidate an in-flight native operation.
        if self
            .values
            .get(&token)
            .is_some_and(|value| Rc::strong_count(value) != 1)
        {
            return Err(CoreError::InvalidArgument("native handle in use".into()));
        }
        self.values.remove(&token);
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn study_native_handles_refuse_stale_foreign_and_reentrant_access() {
        let mut sessions = HandleTable::new();
        let mut dictionaries = HandleTable::new();
        let id = sessions.insert(7).unwrap();
        let other = dictionaries.insert(8).unwrap();
        assert_ne!(id, other);
        assert!(sessions.get(other).is_err());
        assert!(dictionaries.get(id).is_err());
        assert!(sessions.get(0).is_err());
        let cell = sessions.get(id).unwrap();
        let mut borrow = cell.try_borrow_mut().unwrap();
        *borrow = 9;
        assert!(cell.try_borrow_mut().is_err());
        assert!(sessions.close(id).is_err());
        drop(borrow);
        drop(cell);
        sessions.close(id).unwrap();
        sessions.close(id).unwrap();
        assert!(sessions.get(id).is_err());
        assert_ne!(id, sessions.insert(10).unwrap());
        // A table on another engine thread cannot resolve the old opaque token.
        assert!(
            std::thread::spawn(move || HandleTable::<i32>::new().get(id).is_err())
                .join()
                .unwrap()
        );
    }
    #[test]
    fn study_native_handle_capacity_is_bounded() {
        let mut table = HandleTable::new();
        let ids: Vec<_> = (0..MAX_HANDLES).map(|i| table.insert(i).unwrap()).collect();
        assert!(table.insert(MAX_HANDLES).is_err());
        table.close(ids[0]).unwrap();
        assert!(table.insert(MAX_HANDLES).is_ok());
    }
}
