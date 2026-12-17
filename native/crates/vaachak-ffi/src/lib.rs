//! Narrow C ABI. JNI marshaling is separate; no JVM or Android types in the domain.
#![deny(unsafe_op_in_unsafe_fn)]

use std::panic::catch_unwind;
use vaachak_engine::{cache::PageSize, ink::{validate_batch, MAX_POINTS}};

const INVALID: i32 = -1;

#[no_mangle]
pub extern "C" fn vaachak_contract_version() -> i32 {
    1
}

#[no_mangle]
pub extern "C" fn vaachak_page_bytes(width: i32, height: i32) -> i32 {
    catch_unwind(|| {
        let size = PageSize::new(width.try_into().ok()?, height.try_into().ok()?)?;
        i32::try_from(size.rgba_bytes()?).ok()
    }).ok().flatten().unwrap_or(INVALID)
}

/// Validate an entire stroke without retaining caller-owned memory.
///
/// # Safety
/// A non-null `values` must point to `length` initialized, aligned i32 values,
/// readable and immutable for the duration of this synchronous call.
#[no_mangle]
pub unsafe extern "C" fn vaachak_validate_stroke(values: *const i32, length: usize) -> i32 {
    if values.is_null() || length == 0 || length > MAX_POINTS * 3 || !length.is_multiple_of(3) {
        return INVALID;
    }
    catch_unwind(|| {
        // SAFETY: JNI copies bounded input into an owned aligned allocation. The C ABI caller
        // must satisfy the same lifetime/alignment contract; the slice never escapes.
        let slice = unsafe { std::slice::from_raw_parts(values, length) };
        validate_batch(slice).ok().and_then(|count| i32::try_from(count).ok()).unwrap_or(INVALID)
    }).unwrap_or(INVALID)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ffi_dimensions_and_contract() {
        assert_eq!(vaachak_contract_version(), 1);
        assert_eq!(vaachak_page_bytes(1404, 1872), 10_513_152);
        assert_eq!(vaachak_page_bytes(-1, 1), -1);
        assert_eq!(vaachak_page_bytes(4096, 4096), -1);
    }

    #[test]
    fn ffi_stroke_contract() {
        let points = [0, 0, 0, 1_000_000, 1_000_000, 1024];
        // SAFETY: arrays remain live through the synchronous calls; null rejected before read.
        unsafe {
            assert_eq!(vaachak_validate_stroke(points.as_ptr(), points.len()), 2);
            assert_eq!(vaachak_validate_stroke(std::ptr::null(), 3), -1);
            assert_eq!(vaachak_validate_stroke(points.as_ptr(), 0), -1);
            assert_eq!(vaachak_validate_stroke(points.as_ptr(), 2), -1);
            let oversized = vec![0; 18_003];
            assert_eq!(vaachak_validate_stroke(oversized.as_ptr(), oversized.len()), -1);
            let bad = [0, -1, 0];
            assert_eq!(vaachak_validate_stroke(bad.as_ptr(), bad.len()), -1);
        }
    }
}
