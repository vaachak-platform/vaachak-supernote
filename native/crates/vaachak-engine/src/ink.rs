//! Editable committed ink, not live visual rendering. Normalized fixed-point coordinates.
pub const COORD_MAX: i32 = 1_000_000;
pub const PRESSURE_MAX: i32 = 1024;
pub const MAX_POINTS: usize = 6000;
pub const MAX_STROKES: usize = 256;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct Point {
    pub x: i32,
    pub y: i32,
    pub pressure: i32,
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum InkError {
    InvalidBatch,
    InvalidPoint,
    Capacity,
}

pub fn validate_batch(values: &[i32]) -> Result<usize, InkError> {
    if values.is_empty() || !values.len().is_multiple_of(3) || values.len() / 3 > MAX_POINTS {
        return Err(InkError::InvalidBatch);
    }
    for point in values.chunks_exact(3) {
        if !(0..=COORD_MAX).contains(&point[0]) || !(0..=COORD_MAX).contains(&point[1]) || !(0..=PRESSURE_MAX).contains(&point[2]) {
            return Err(InkError::InvalidPoint);
        }
    }
    Ok(values.len() / 3)
}

#[derive(Default)]
pub struct InkPage {
    committed: Vec<Vec<Point>>,
    redo: Vec<Vec<Point>>,
    points: usize,
}

impl InkPage {
    pub fn strokes(&self) -> &[Vec<Point>] {
        &self.committed
    }

    pub fn point_count(&self) -> usize {
        self.points
    }

    pub fn commit(&mut self, values: &[i32]) -> Result<(), InkError> {
        let count = validate_batch(values)?;
        if self.committed.len() >= MAX_STROKES || count > MAX_POINTS - self.points {
            return Err(InkError::Capacity);
        }
        let stroke = values.chunks_exact(3).map(|p| Point { x: p[0], y: p[1], pressure: p[2] }).collect();
        self.redo.clear();
        self.committed.push(stroke);
        self.points += count;
        Ok(())
    }

    pub fn undo(&mut self) -> bool {
        if let Some(stroke) = self.committed.pop() {
            self.points -= stroke.len();
            self.redo.push(stroke);
            true
        } else {
            false
        }
    }

    pub fn redo(&mut self) -> bool {
        if let Some(stroke) = self.redo.pop() {
            self.points += stroke.len();
            self.committed.push(stroke);
            true
        } else {
            false
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn validates_bounds_and_length() {
        assert_eq!(validate_batch(&[0, COORD_MAX, PRESSURE_MAX]), Ok(1));
        assert_eq!(validate_batch(&[]), Err(InkError::InvalidBatch));
        assert_eq!(validate_batch(&[1, 2]), Err(InkError::InvalidBatch));
        for input in [[-1, 0, 0], [0, COORD_MAX + 1, 0], [0, 0, -1], [0, 0, PRESSURE_MAX + 1]] {
            assert_eq!(validate_batch(&input), Err(InkError::InvalidPoint));
        }
        assert!(validate_batch(&vec![0; (MAX_POINTS + 1) * 3]).is_err());
    }

    #[test]
    fn undo_redo_and_new_commit() {
        let mut page = InkPage::default();
        assert!(!page.undo());
        assert!(!page.redo());
        page.commit(&[0, 0, 1, 5, 6, 7]).unwrap();
        page.commit(&[1, 2, 3]).unwrap();
        assert_eq!(page.point_count(), 3);
        assert!(page.undo());
        assert_eq!(page.point_count(), 2);
        assert!(page.redo());
        assert_eq!(page.strokes()[1][0], Point { x: 1, y: 2, pressure: 3 });
        assert!(page.undo());
        page.commit(&[3, 3, 3]).unwrap();
        assert!(!page.redo());
        assert_eq!(page.point_count(), 3);
    }

    #[test]
    fn capacity_failure_preserves_committed_and_redo() {
        let mut page = InkPage::default();
        page.commit(&vec![0; MAX_POINTS * 3]).unwrap();
        assert_eq!(page.commit(&[0, 0, 0]), Err(InkError::Capacity));
        assert!(page.undo());
        assert!(page.commit(&[-1, 0, 0]).is_err());
        assert!(page.redo());
        assert_eq!(page.point_count(), MAX_POINTS);
    }

    #[test]
    fn stroke_limit() {
        let mut page = InkPage::default();
        for _ in 0..MAX_STROKES {
            page.commit(&[0, 0, 0]).unwrap();
        }
        assert_eq!(page.commit(&[0, 0, 0]), Err(InkError::Capacity));
        assert_eq!(page.strokes().len(), MAX_STROKES);
    }
}
