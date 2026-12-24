use crate::product::Quantity;
use vstd::prelude::*;

verus! {

// article:begin order-types
/// 受注。BR-01（1 受注 = 1 届け先 = 1 商品）は、商品・届け先が 1 つずつのフィールドで表す。
/// INV-02（出荷日は届け日の前日）は `Decider` が作るときに保つ。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Order {
    pub id: u64,
    pub customer: u64,
    pub product: u64,
    pub quantity: Quantity,
    pub destination: u64,
    pub delivery_date: i64,
    pub ship_date: i64,
}

/// 受注の状態。状態モデル：[*] → 受注済 → 出荷済。`Initial` は [*]（まだ受け付けていない）。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum OrderState {
    Initial,
    Placed(Order),
    Shipped(Order),
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum OrderCommand {
    PlaceOrder {
        order_id: u64,
        customer: u64,
        product: u64,
        quantity: Quantity,
        destination: u64,
        delivery_date: i64,
    },
    Ship { order_id: u64 },
    /// 届け日変更（BUC-04）。`stock_enough` は、変更後の出荷日に花材が足りるか（INV-11）。
    ChangeDeliveryDate { order_id: u64, new_date: i64, stock_enough: bool },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum OrderEvent {
    OrderPlaced(Order),
    OrderShipped { order_id: u64 },
    DeliveryDateChanged { order_id: u64, new_date: i64, new_ship_date: i64 },
}

/// コマンドを拒否する理由。
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum OrderError {
    AlreadyPlaced { order_id: u64 },
    NotPlaced { order_id: u64 },
    AlreadyShipped { order_id: u64 },
    OrderIdMismatch { expected: u64, actual: u64 },
    InsufficientStock { order_id: u64, ship_date: i64 },
    /// 届け日の前日が表せない（仮定 A-R2。Scala 版にはない失敗）
    DeliveryDateOutOfRange { delivery_date: i64 },
}
// article:end order-types

// article:begin order-spec
/// event を state に適用できるか（`evolve` の事前条件）。
pub open spec fn can_apply(state: OrderState, event: OrderEvent) -> bool {
    match state {
        OrderState::Initial => event is OrderPlaced,
        OrderState::Placed(o) => match event {
            OrderEvent::OrderShipped { order_id } => order_id == o.id,
            OrderEvent::DeliveryDateChanged { order_id, new_date, new_ship_date } =>
                order_id == o.id && new_ship_date + 1 == new_date,
            _ => false,
        },
        OrderState::Shipped(_) => false,
    }
}

/// 1 つのイベントを適用した状態（仕様）。
pub open spec fn evolve_spec(state: OrderState, event: OrderEvent) -> OrderState {
    match (state, event) {
        (OrderState::Initial, OrderEvent::OrderPlaced(o)) => OrderState::Placed(o),
        (OrderState::Placed(o), OrderEvent::OrderShipped { .. }) => OrderState::Shipped(o),
        (OrderState::Placed(o), OrderEvent::DeliveryDateChanged { new_date, new_ship_date, .. }) =>
            OrderState::Placed(Order { delivery_date: new_date, ship_date: new_ship_date, ..o }),
        _ => state,
    }
}

/// events を順に適用できるか。
pub open spec fn applicable(state: OrderState, events: Seq<OrderEvent>) -> bool
    decreases events.len(),
{
    if events.len() == 0 {
        true
    } else {
        can_apply(state, events[0]) && applicable(evolve_spec(state, events[0]), events.skip(1))
    }
}

/// 履歴の再生（仕様）。
pub open spec fn replay_spec(state: OrderState, events: Seq<OrderEvent>) -> OrderState
    decreases events.len(),
{
    if events.len() == 0 {
        state
    } else {
        replay_spec(evolve_spec(state, events[0]), events.skip(1))
    }
}
// article:end order-spec

// article:begin order-day-before
/// 前日。`i64::MIN` の前日は表せない（第 1 章と同じ端）。
fn day_before(day: i64) -> (r: Option<i64>)
    ensures
        day == i64::MIN <==> r is None,
        r is Some ==> r->Some_0 + 1 == day,
{
    if day == i64::MIN {
        None
    } else {
        Some(day - 1)
    }
}
// article:end order-day-before

// article:begin order-evolve
pub fn evolve(state: OrderState, event: OrderEvent) -> (r: OrderState)
    requires
        can_apply(state, event),
    ensures
        r == evolve_spec(state, event),
{
    match (state, event) {
        (OrderState::Initial, OrderEvent::OrderPlaced(o)) => OrderState::Placed(o),
        (OrderState::Placed(o), OrderEvent::OrderShipped { .. }) => OrderState::Shipped(o),
        (OrderState::Placed(o), OrderEvent::DeliveryDateChanged { new_date, new_ship_date, .. }) =>
            OrderState::Placed(Order { delivery_date: new_date, ship_date: new_ship_date, ..o }),
        _ => state,
    }
}
// article:end order-evolve

// article:begin order-decide
pub fn decide(state: OrderState, command: OrderCommand) -> (r: Result<Vec<OrderEvent>, OrderError>)
    ensures
        r is Ok ==> applicable(state, r->Ok_0@),
        // INV-09（前半）：出荷できるのは受注済の受注だけ
        command is Ship && !(state is Placed) ==> r is Err,
{
    match command {
        OrderCommand::PlaceOrder { order_id, customer, product, quantity, destination, delivery_date } => {
            match state {
                OrderState::Initial => match day_before(delivery_date) {
                    None => Err(OrderError::DeliveryDateOutOfRange { delivery_date }),
                    Some(ship_date) => {
                        let order = Order {
                            id: order_id,
                            customer,
                            product,
                            quantity,
                            destination,
                            delivery_date,
                            ship_date,
                        };
                        let mut events = Vec::new();
                        events.push(OrderEvent::OrderPlaced(order));
                        proof {
                            assert(events@ =~= seq![OrderEvent::OrderPlaced(order)]);
                            assert(events@.skip(1) =~= Seq::<OrderEvent>::empty());
                            reveal_with_fuel(applicable, 2);
                        }
                        Ok(events)
                    },
                },
                _ => Err(OrderError::AlreadyPlaced { order_id }),
            }
        },
        OrderCommand::Ship { order_id } => match state {
            OrderState::Initial => Err(OrderError::NotPlaced { order_id }),
            OrderState::Placed(o) => {
                if o.id == order_id {
                    let mut events = Vec::new();
                    events.push(OrderEvent::OrderShipped { order_id });
                    proof {
                        assert(events@ =~= seq![OrderEvent::OrderShipped { order_id }]);
                        assert(events@.skip(1) =~= Seq::<OrderEvent>::empty());
                            reveal_with_fuel(applicable, 2);
                    }
                    Ok(events)
                } else {
                    Err(OrderError::OrderIdMismatch { expected: o.id, actual: order_id })
                }
            },
            OrderState::Shipped(o) => {
                if o.id == order_id {
                    Err(OrderError::AlreadyShipped { order_id })
                } else {
                    Err(OrderError::OrderIdMismatch { expected: o.id, actual: order_id })
                }
            },
        },
        OrderCommand::ChangeDeliveryDate { order_id, new_date, stock_enough } => match state {
            OrderState::Initial => Err(OrderError::NotPlaced { order_id }),
            OrderState::Placed(o) => {
                if o.id != order_id {
                    Err(OrderError::OrderIdMismatch { expected: o.id, actual: order_id })
                } else {
                    match day_before(new_date) {
                        None => Err(OrderError::DeliveryDateOutOfRange { delivery_date: new_date }),
                        Some(new_ship_date) => {
                            if !stock_enough {
                                Err(OrderError::InsufficientStock { order_id, ship_date: new_ship_date })
                            } else {
                                let mut events = Vec::new();
                                events.push(
                                    OrderEvent::DeliveryDateChanged { order_id, new_date, new_ship_date },
                                );
                                proof {
                                    assert(events@ =~= seq![
                                        OrderEvent::DeliveryDateChanged { order_id, new_date, new_ship_date },
                                    ]);
                                    assert(events@.skip(1) =~= Seq::<OrderEvent>::empty());
                            reveal_with_fuel(applicable, 2);
                                }
                                Ok(events)
                            }
                        },
                    }
                }
            },
            OrderState::Shipped(o) => {
                if o.id == order_id {
                    Err(OrderError::AlreadyShipped { order_id })
                } else {
                    Err(OrderError::OrderIdMismatch { expected: o.id, actual: order_id })
                }
            },
        },
    }
}
// article:end order-decide

// article:begin order-replay
/// 履歴の再生。証明とテストのためだけに置く。
pub fn replay(state: OrderState, events: &Vec<OrderEvent>) -> (r: OrderState)
    requires
        applicable(state, events@),
    ensures
        r == replay_spec(state, events@),
{
    let mut s = state;
    let mut i: usize = 0;
    proof {
        assert(events@.skip(0) =~= events@);
    }
    while i < events.len()
        invariant
            0 <= i <= events.len(),
            applicable(s, events@.skip(i as int)),
            replay_spec(s, events@.skip(i as int)) == replay_spec(state, events@),
            // 先頭から i 個を適用したときの状態が s
        decreases events.len() - i,
    {
        proof {
            assert(events@.skip(i as int).skip(1) =~= events@.skip(i as int + 1));
        }
        s = evolve(s, events[i]);
        i += 1;
    }
    proof {
        assert(events@.skip(events.len() as int) =~= Seq::<OrderEvent>::empty());
    }
    s
}
// article:end order-replay

// article:begin order-shipped-count
/// 履歴の中の `OrderShipped` の数。
pub open spec fn shipped_count(events: Seq<OrderEvent>) -> int
    decreases events.len(),
{
    if events.len() == 0 {
        0
    } else {
        (if events[0] is OrderShipped { 1int } else { 0int }) + shipped_count(events.skip(1))
    }
}

/// 状態から先に出荷されうる回数の上限。
pub open spec fn ship_budget(state: OrderState) -> int {
    match state {
        OrderState::Initial => 1,
        OrderState::Placed(_) => 1,
        OrderState::Shipped(_) => 0,
    }
}
// article:end order-shipped-count

// article:begin order-shipped-at-most-once
/// INV-09（履歴全体）：適用できるイベント列の中の `OrderShipped` は、状態に応じた上限を超えない。
/// 履歴の長さに上限はない（`Seq` の長さによる帰納）。
pub proof fn shipped_at_most_once(state: OrderState, events: Seq<OrderEvent>)
    requires
        applicable(state, events),
    ensures
        shipped_count(events) <= ship_budget(state),
    decreases events.len(),
{
    if events.len() > 0 {
        shipped_at_most_once(evolve_spec(state, events[0]), events.skip(1));
    }
}
// article:end order-shipped-at-most-once

} // verus!

#[cfg(test)]
mod tests {
    use super::*;
    use proptest::prelude::*;

    const DEC_25: i64 = 20812;

    fn place_command() -> OrderCommand {
        OrderCommand::PlaceOrder {
            order_id: 1,
            customer: 10,
            product: 20,
            quantity: Quantity::new(3).unwrap(),
            destination: 30,
            delivery_date: DEC_25,
        }
    }

    fn placed_order() -> Order {
        match decide(OrderState::Initial, place_command()) {
            Ok(events) => match events[0] {
                OrderEvent::OrderPlaced(o) => o,
                other => panic!("OrderPlaced のはずが {other:?}"),
            },
            Err(e) => panic!("受付できるはずが {e:?}"),
        }
    }

    #[test]
    fn placing_an_order_ships_the_day_before_delivery() {
        let o = placed_order();
        assert_eq!((o.delivery_date, o.ship_date), (DEC_25, DEC_25 - 1));
        assert_eq!((o.product, o.destination, o.quantity.get()), (20, 30, 3));
    }

    #[test]
    fn an_order_cannot_be_placed_twice() {
        let r = decide(OrderState::Placed(placed_order()), place_command());
        assert_eq!(r, Err(OrderError::AlreadyPlaced { order_id: 1 }));
    }

    #[test]
    fn the_earliest_delivery_date_is_rejected() {
        let c = OrderCommand::PlaceOrder {
            order_id: 1,
            customer: 10,
            product: 20,
            quantity: Quantity::new(3).unwrap(),
            destination: 30,
            delivery_date: i64::MIN,
        };
        assert_eq!(
            decide(OrderState::Initial, c),
            Err(OrderError::DeliveryDateOutOfRange { delivery_date: i64::MIN })
        );
    }

    // article:begin ship-tests
    #[test]
    fn a_placed_order_can_ship() {
        let r = decide(OrderState::Placed(placed_order()), OrderCommand::Ship { order_id: 1 });
        assert_eq!(r, Ok(vec![OrderEvent::OrderShipped { order_id: 1 }]));
    }

    #[test]
    fn an_order_not_yet_placed_cannot_ship() {
        let r = decide(OrderState::Initial, OrderCommand::Ship { order_id: 1 });
        assert_eq!(r, Err(OrderError::NotPlaced { order_id: 1 }));
    }

    #[test]
    fn a_shipped_order_cannot_ship_again() {
        let r = decide(OrderState::Shipped(placed_order()), OrderCommand::Ship { order_id: 1 });
        assert_eq!(r, Err(OrderError::AlreadyShipped { order_id: 1 }));
    }

    #[test]
    fn shipping_another_order_is_a_mismatch() {
        let r = decide(OrderState::Placed(placed_order()), OrderCommand::Ship { order_id: 99 });
        assert_eq!(r, Err(OrderError::OrderIdMismatch { expected: 1, actual: 99 }));
    }
    // article:end ship-tests

    #[test]
    fn changing_the_delivery_date_moves_the_ship_date() {
        let c = OrderCommand::ChangeDeliveryDate { order_id: 1, new_date: DEC_25 + 2, stock_enough: true };
        let events = decide(OrderState::Placed(placed_order()), c).unwrap();
        match evolve(OrderState::Placed(placed_order()), events[0]) {
            OrderState::Placed(o) => assert_eq!((o.delivery_date, o.ship_date), (DEC_25 + 2, DEC_25 + 1)),
            other => panic!("Placed のはずが {other:?}"),
        }
    }

    #[test]
    fn changing_the_date_needs_enough_stock() {
        let c = OrderCommand::ChangeDeliveryDate { order_id: 1, new_date: DEC_25 + 2, stock_enough: false };
        assert_eq!(
            decide(OrderState::Placed(placed_order()), c),
            Err(OrderError::InsufficientStock { order_id: 1, ship_date: DEC_25 + 1 })
        );
    }

    #[test]
    fn a_shipped_order_rejects_every_date_change() {
        let c = OrderCommand::ChangeDeliveryDate { order_id: 1, new_date: DEC_25 + 2, stock_enough: true };
        assert_eq!(
            decide(OrderState::Shipped(placed_order()), c),
            Err(OrderError::AlreadyShipped { order_id: 1 })
        );
    }

    // article:begin ship-sequence-test
    #[test]
    fn place_ship_ship_records_one_shipment() {
        let mut state = OrderState::Initial;
        let mut history = Vec::new();
        for c in [place_command(), OrderCommand::Ship { order_id: 1 }, OrderCommand::Ship { order_id: 1 }] {
            if let Ok(events) = decide(state, c) {
                for e in events {
                    state = evolve(state, e);
                    history.push(e);
                }
            }
        }
        assert!(matches!(state, OrderState::Shipped(_)));
        assert_eq!(history.len(), 2);
        assert_eq!(history[1], OrderEvent::OrderShipped { order_id: 1 });
    }
    // article:end ship-sequence-test

    // article:begin ship-property
    fn arbitrary_command() -> impl Strategy<Value = OrderCommand> {
        prop_oneof![
            (any::<u64>(), any::<i64>()).prop_map(|(id, d)| OrderCommand::PlaceOrder {
                order_id: id % 3,
                customer: 1,
                product: 1,
                quantity: Quantity::new(1).unwrap(),
                destination: 1,
                delivery_date: d,
            }),
            (0u64..3).prop_map(|id| OrderCommand::Ship { order_id: id }),
            (0u64..3, any::<i64>(), any::<bool>()).prop_map(|(id, d, ok)| {
                OrderCommand::ChangeDeliveryDate { order_id: id, new_date: d, stock_enough: ok }
            }),
        ]
    }

    proptest! {
        #[test]
        fn at_most_one_shipment_in_any_command_sequence(cs in proptest::collection::vec(arbitrary_command(), 0..30)) {
            let mut state = OrderState::Initial;
            let mut shipped = 0;
            for c in cs {
                if let Ok(events) = decide(state, c) {
                    for e in events {
                        if matches!(e, OrderEvent::OrderShipped { .. }) { shipped += 1; }
                        state = evolve(state, e);
                    }
                }
            }
            prop_assert!(shipped <= 1);
        }
    }
    // article:end ship-property

    #[test]
    fn replay_rebuilds_the_state() {
        let o = placed_order();
        let history = vec![OrderEvent::OrderPlaced(o), OrderEvent::OrderShipped { order_id: 1 }];
        assert_eq!(replay(OrderState::Initial, &history), OrderState::Shipped(o));
    }
}

// article:begin ship-proof
#[cfg(kani)]
mod proofs {
    use super::*;

    /// 3 コマンドまでの、あらゆる列で、出荷は多くて 1 回
    #[kani::proof]
    #[kani::unwind(5)]
    fn at_most_one_shipment_in_three_commands() {
        let mut state = OrderState::Initial;
        let mut shipped = 0u32;
        for _ in 0..3 {
            let command = match kani::any::<u8>() % 3 {
                0 => OrderCommand::PlaceOrder {
                    order_id: kani::any(),
                    customer: kani::any(),
                    product: kani::any(),
                    quantity: Quantity::new(1).unwrap(),
                    destination: kani::any(),
                    delivery_date: kani::any(),
                },
                1 => OrderCommand::Ship { order_id: kani::any() },
                _ => OrderCommand::ChangeDeliveryDate {
                    order_id: kani::any(),
                    new_date: kani::any(),
                    stock_enough: kani::any(),
                },
            };
            if let Ok(events) = decide(state, command) {
                for e in events {
                    if matches!(e, OrderEvent::OrderShipped { .. }) {
                        shipped += 1;
                    }
                    state = evolve(state, e);
                }
            }
        }
        assert!(shipped <= 1);
    }
}
// article:end ship-proof
