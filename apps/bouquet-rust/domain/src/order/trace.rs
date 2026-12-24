//! 第 7 章：TLC が見つけた反例の列を、Rust の `decide`・`evolve` に流す。
//!
//! モデル（`Bouquet.tla`）は、検査の一部を外した構成（`Bouquet_NoStateCheck`・`Bouquet_NoStockCheck`）で、
//! 約束が破られる最短の動作列を出す。Rust の実装が、**その列の破れる一歩を拒む**ことを確かめる。
//! 列は TLC の出力から手で書き写した（自動では読まない）。

#[cfg(test)]
mod tests {
    use crate::order::{
        decide, evolve, Order, OrderCommand, OrderError, OrderEvent, OrderState,
    };
    use crate::product::Quantity;

    // article:begin trace-apply
    /// コマンドを判断し、出たイベントをすべて適用した状態を返す（`Decider` の 1 手）
    fn step(state: OrderState, command: OrderCommand) -> Result<OrderState, OrderError> {
        let events: Vec<OrderEvent> = decide(state, command)?;
        Ok(events.into_iter().fold(state, evolve))
    }
    // article:end trace-apply

    fn place(delivery_date: i64) -> OrderCommand {
        OrderCommand::PlaceOrder {
            order_id: 1,
            customer: 10,
            product: 20,
            quantity: Quantity::new(1).unwrap(),
            destination: 30,
            delivery_date,
        }
    }

    fn placed(state: OrderState) -> Order {
        match state {
            OrderState::Placed(o) => o,
            other => panic!("受注済のはずが {other:?}"),
        }
    }

    // article:begin trace-no-state-check
    /// `Bouquet_NoStateCheck` の反例（`ShippedDateFixed` が破れる）。
    /// モデルの動作列：PlaceOrder("o1")（届け日 2）→ Ship("o1") → ChangeDate("o1")（届け日 3）
    #[test]
    fn the_trace_that_changes_the_date_after_shipping_is_stopped_at_the_last_step() {
        let s1 = step(OrderState::Initial, place(2)).expect("PlaceOrder は通る");
        assert_eq!(placed(s1).ship_date, 1, "モデルの出荷日 d - 1 と同じ");

        let s2 = step(s1, OrderCommand::Ship { order_id: 1 }).expect("Ship は通る");
        assert!(matches!(s2, OrderState::Shipped(_)));

        let s3 = step(
            s2,
            OrderCommand::ChangeDeliveryDate { order_id: 1, new_date: 3, stock_enough: true },
        );
        assert_eq!(s3, Err(OrderError::AlreadyShipped { order_id: 1 }), "モデルが外していた検査を、実装は持つ");
    }
    // article:end trace-no-state-check

    // article:begin trace-no-stock-check
    /// `Bouquet_NoStockCheck` の反例（`ReservedEnough` が破れる）。
    /// モデルの動作列：PlaceOrder("o1")（届け日 3）→ ChangeDate("o1")（届け日 2。変更後の出荷日に花材が足りない）
    #[test]
    fn the_trace_that_changes_the_date_without_enough_stock_is_stopped_at_the_last_step() {
        let s1 = step(OrderState::Initial, place(3)).expect("PlaceOrder は通る");

        let s2 = step(
            s1,
            OrderCommand::ChangeDeliveryDate { order_id: 1, new_date: 2, stock_enough: false },
        );
        assert_eq!(
            s2,
            Err(OrderError::InsufficientStock { order_id: 1, ship_date: 1 }),
            "足りるかは、コマンドが持ち込む（INV-11）。足りないなら、拒む"
        );
        assert_eq!(placed(s1).delivery_date, 3, "拒んだので、状態は変わらない");
    }
    // article:end trace-no-stock-check

    // article:begin trace-clock
    /// モデルの `Ship` は「今日 = 届け日 - 1」を要求する（時計がある）。Rust の `decide` には時計がない。
    /// 日が来る前の出荷は、この実装では**止まらない**。時間の約束は、モデルにだけある
    #[test]
    fn the_decider_has_no_clock_so_an_early_shipment_is_accepted() {
        let s1 = step(OrderState::Initial, place(100)).expect("PlaceOrder は通る");
        let s2 = step(s1, OrderCommand::Ship { order_id: 1 });
        assert!(matches!(s2, Ok(OrderState::Shipped(_))));
    }
    // article:end trace-clock
}
