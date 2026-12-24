pub mod fefo;
pub mod projection;
pub mod stock;

pub use fefo::allocate_fefo;
pub use projection::{projected_stock_exec, Incoming, Outgoing, PLAN_COUNT_MAX, PLAN_QUANTITY_MAX};
pub use stock::{
    allocate, consume_pick, decide, evolve, release_pick, replay_allocations, reserve_pick, usable_total,
    InventoryCommand, InventoryError, InventoryEvent, Lot, Pick, LOT_MAX,
};
