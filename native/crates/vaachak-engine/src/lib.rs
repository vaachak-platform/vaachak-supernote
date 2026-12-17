//! Android-independent, offline reader and ink primitives. No vendor API calls.
#![forbid(unsafe_code)]

pub mod cache;
pub mod ink;
pub mod reader;
pub mod refresh;
pub mod source;
