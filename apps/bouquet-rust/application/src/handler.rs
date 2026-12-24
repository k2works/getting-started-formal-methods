use crate::store::{CommandId, InMemoryEventStore, StoreError, StreamId};
use bouquet_domain::order::{decide, evolve, OrderCommand, OrderError, OrderEvent, OrderState};
use std::sync::Arc;

/// application が返すエラー。業務ルールの拒否は、domain のエラーをそのまま包む。
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum AppError {
    OrderRejected(OrderError),
    /// 再試行しても、期待する版が合わなかった。呼び出し側が判断する
    Conflict { expected: usize, actual: usize },
    /// 同じ commandId は処理済（INV-14）
    Duplicate(CommandId),
    /// 届け日変更の回数の上限（仮定 A-35。上限がないと L-01 に反例）
    ChangeLimitReached { order_id: u64, limit: usize },
    /// 変更後の出荷日が、現在日より前（仮定 A-30）
    ShipDateInPast { order_id: u64, ship_date: i64, today: i64 },
}

/// 届け日変更の回数の上限（仮定 A-35。2026-12-23 に k2works が 3 回と決めた）
pub const MAX_DELIVERY_CHANGES: usize = 3;
/// 版が合わなかったときの、読み直しての再試行の回数
pub const MAX_RETRIES: usize = 3;

type Hook = Box<dyn Fn(usize) + Send + Sync>;

// article:begin handler
/// コマンドハンドラ：読む → 判断（`decide`）→ 追記 → 競合なら読み直して再試行。業務ルールは `decide` にだけある。
///
/// この Rust 版は、受注の 1 ストリームに絞る（Scala 版は、在庫の複数ストリームを 1 回の追記にまとめる。ADR 0009）。
/// 現在日（A-30）は、呼び出し側が値で渡す。
pub struct CommandHandler {
    store: Arc<InMemoryEventStore<OrderEvent>>,
    max_retries: usize,
    /// テスト用：読んだ直後に呼ぶ（別の書き手が割り込む場面を作る）。引数は、何回目の試行か
    after_load: Option<Hook>,
}
// article:end handler

impl CommandHandler {
    pub fn new() -> Self {
        CommandHandler { store: Arc::new(InMemoryEventStore::new()), max_retries: MAX_RETRIES, after_load: None }
    }

    /// 別の書き手（別のハンドラ・テスト）と同じストアを共有するために、持ち手を渡す
    pub fn store(&self) -> Arc<InMemoryEventStore<OrderEvent>> {
        self.store.clone()
    }

    pub fn place_order(&self, command_id: CommandId, command: OrderCommand) -> Result<(), AppError> {
        let order_id = match command {
            OrderCommand::PlaceOrder { order_id, .. } => order_id,
            _ => panic!("PlaceOrder のはず"),
        };
        self.retrying(command_id, order_id, |_, _| Ok(command))
    }

    pub fn ship(&self, command_id: CommandId, order_id: u64) -> Result<(), AppError> {
        self.retrying(command_id, order_id, |_, _| Ok(OrderCommand::Ship { order_id }))
    }

    // article:begin change-delivery-date
    /// 届け日変更。足りるか（`stock_enough`）は、呼び出し側が持ち込む（INV-11。在庫のストリームは、この版にはない）。
    /// 現在日（A-30）と回数の上限（A-35）は、`decide` の外のここで検査する。
    pub fn change_delivery_date(
        &self,
        command_id: CommandId,
        order_id: u64,
        new_date: i64,
        stock_enough: bool,
        today: i64,
    ) -> Result<(), AppError> {
        self.retrying(command_id, order_id, |state, changes| {
            if matches!(state, OrderState::Placed(_)) {
                if changes >= MAX_DELIVERY_CHANGES {
                    return Err(AppError::ChangeLimitReached { order_id, limit: MAX_DELIVERY_CHANGES });
                }
                if let Some(ship_date) = new_date.checked_sub(1) {
                    if ship_date < today {
                        return Err(AppError::ShipDateInPast { order_id, ship_date, today });
                    }
                }
            }
            Ok(OrderCommand::ChangeDeliveryDate { order_id, new_date, stock_enough })
        })
    }
    // article:end change-delivery-date

    // article:begin retrying
    /// 処理済なら `Duplicate`。版の競合のときだけ、上限まで最初から読み直して再試行する。
    fn retrying(
        &self,
        command_id: CommandId,
        order_id: u64,
        prepare: impl Fn(OrderState, usize) -> Result<OrderCommand, AppError>,
    ) -> Result<(), AppError> {
        let stream = StreamId(order_id);
        let mut attempt = 0;
        loop {
            // 処理済の commandId は判断し直さない（INV-14）。追記の側でも検査しているので、すれ違っても二重にはならない
            if self.store.processed(&command_id) {
                return Err(AppError::Duplicate(command_id));
            }
            let (version, events) = self.store.load(stream);
            if let Some(hook) = &self.after_load {
                hook(attempt);
            }
            let state = events.iter().fold(OrderState::Initial, |s, e| evolve(s, *e));
            let changes = events.iter().filter(|e| matches!(e, OrderEvent::DeliveryDateChanged { .. })).count();
            let command = prepare(state, changes)?;
            let new_events = decide(state, command).map_err(AppError::OrderRejected)?;
            match self.store.append(&command_id, stream, version, new_events) {
                Ok(()) => return Ok(()),
                Err(StoreError::DuplicateCommand(id)) => return Err(AppError::Duplicate(id)),
                Err(StoreError::VersionConflict { expected, actual }) => {
                    if attempt >= self.max_retries {
                        return Err(AppError::Conflict { expected, actual });
                    }
                    attempt += 1;
                }
            }
        }
    }
    // article:end retrying
}

impl Default for CommandHandler {
    fn default() -> Self {
        Self::new()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use bouquet_domain::product::Quantity;
    use std::sync::{Arc, Mutex};

    fn cid(s: &str) -> CommandId {
        CommandId(s.to_string())
    }

    fn place(order_id: u64, delivery_date: i64) -> OrderCommand {
        OrderCommand::PlaceOrder {
            order_id,
            customer: 10,
            product: 20,
            quantity: Quantity::new(1).unwrap(),
            destination: 30,
            delivery_date,
        }
    }

    fn versions(h: &CommandHandler, order_id: u64) -> usize {
        h.store().load(StreamId(order_id)).0
    }

    #[test]
    fn an_order_is_placed_and_shipped_through_the_store() {
        let h = CommandHandler::new();
        assert_eq!(h.place_order(cid("c1"), place(1, 100)), Ok(()));
        assert_eq!(h.ship(cid("c2"), 1), Ok(()));
        assert_eq!(versions(&h, 1), 2);
    }

    #[test]
    fn a_domain_rejection_is_wrapped_and_nothing_is_written() {
        let h = CommandHandler::new();
        h.place_order(cid("c1"), place(1, 100)).unwrap();
        h.ship(cid("c2"), 1).unwrap();
        let r = h.ship(cid("c3"), 1);
        assert_eq!(r, Err(AppError::OrderRejected(OrderError::AlreadyShipped { order_id: 1 })));
        assert_eq!(versions(&h, 1), 2);
    }

    #[test]
    fn a_resent_command_is_not_applied_twice() {
        let h = CommandHandler::new();
        h.place_order(cid("c1"), place(1, 100)).unwrap();
        assert_eq!(h.place_order(cid("c1"), place(1, 100)), Err(AppError::Duplicate(cid("c1"))));
        assert_eq!(versions(&h, 1), 1);
    }

    // article:begin limit-test
    #[test]
    fn the_fourth_change_of_the_delivery_date_is_refused() {
        let h = CommandHandler::new();
        h.place_order(cid("c0"), place(1, 100)).unwrap();
        for (i, date) in [101, 102, 103].into_iter().enumerate() {
            let r = h.change_delivery_date(cid(&format!("c{}", i + 1)), 1, date, true, 1);
            assert_eq!(r, Ok(()), "{} 回目は通る", i + 1);
        }
        let r = h.change_delivery_date(cid("c4"), 1, 104, true, 1);
        assert_eq!(r, Err(AppError::ChangeLimitReached { order_id: 1, limit: 3 }));
        assert_eq!(versions(&h, 1), 4, "拒んだので、書いていない");
    }
    // article:end limit-test

    #[test]
    fn a_ship_date_in_the_past_is_refused() {
        let h = CommandHandler::new();
        h.place_order(cid("c0"), place(1, 100)).unwrap();
        let r = h.change_delivery_date(cid("c1"), 1, 5, true, 10);
        assert_eq!(r, Err(AppError::ShipDateInPast { order_id: 1, ship_date: 4, today: 10 }));
    }

    // article:begin retry-test
    /// 読んだ直後に、別の書き手が同じストリームへ追記する。1 回目の追記は版が合わず、読み直して通る
    #[test]
    fn a_conflict_is_retried_from_a_fresh_read() {
        let mut h = CommandHandler::new();
        h.place_order(cid("c0"), place(1, 100)).unwrap();
        h.place_order(cid("other"), place(2, 100)).unwrap();
        let interloper = Arc::new(Mutex::new(Some(())));
        let store = h.store();
        let hook: Hook = Box::new(move |_attempt| {
            if interloper.lock().unwrap().take().is_some() {
                // 別の書き手が、受注 1 に変更を 1 回書き込む（1 回目の読みを古くする）
                let (v, _) = store.load(StreamId(1));
                let ev = OrderEvent::DeliveryDateChanged { order_id: 1, new_date: 150, new_ship_date: 149 };
                store.append(&cid("interloper"), StreamId(1), v, vec![ev]).unwrap();
            }
        });
        h.after_load = Some(hook);
        let r = h.change_delivery_date(cid("c1"), 1, 160, true, 1);
        assert_eq!(r, Ok(()), "読み直して、再試行で通る");
        assert_eq!(versions(&h, 1), 3, "受付 1 + 別の書き手 1 + 自分 1");
    }
    // article:end retry-test

    #[test]
    fn a_conflict_that_never_clears_is_returned_after_the_retries() {
        let mut h = CommandHandler::new();
        h.place_order(cid("c0"), place(1, 100)).unwrap();
        let n = Arc::new(Mutex::new(0u32));
        let store = h.store();
        h.after_load = Some(Box::new(move |_| {
            let mut k = n.lock().unwrap();
            *k += 1;
            let (v, _) = store.load(StreamId(1));
            let ev = OrderEvent::DeliveryDateChanged { order_id: 1, new_date: 150, new_ship_date: 149 };
            store.append(&cid(&format!("i{k}")), StreamId(1), v, vec![ev]).unwrap();
        }));
        let r = h.ship(cid("c1"), 1);
        assert!(matches!(r, Err(AppError::Conflict { .. })), "{r:?}");
    }
}
