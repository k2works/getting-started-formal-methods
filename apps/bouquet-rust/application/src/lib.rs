//! 花束 WEB ショップの application（Rust 版）。Scala 版 `apps/bouquet/application` の、受注の流れに絞った写し。

#[allow(unused_imports)]
use vstd::prelude::*;

pub mod handler;
pub mod store;

pub use handler::{AppError, CommandHandler, MAX_DELIVERY_CHANGES, MAX_RETRIES};
pub use store::{append_if_version, AppendError, CommandId, InMemoryEventStore, StoreError, StreamId};
