pub mod decider;
pub mod shipping;
pub mod typestate;
#[cfg(test)]
mod trace;

pub use decider::{
    decide, evolve, replay, Order, OrderCommand, OrderError, OrderEvent, OrderState,
};
pub use shipping::{ship_date, Day, DeliveryDate, ShipDate};
