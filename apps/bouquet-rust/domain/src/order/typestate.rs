//! 比較用：状態を型に持たせる書き方（typestate）。
//!
//! 出荷は `self` を消費して `Shipped` を返すので、二重出荷はコンパイルが通らない。
//! ただし、状態が型なので、実行時に決まる状態（イベント列の再生）には使えない。

use std::marker::PhantomData;

// article:begin typestate
pub struct Placed;
pub struct Shipped;

pub struct TypedOrder<S> {
    id: u64,
    state: PhantomData<S>,
}

impl TypedOrder<Placed> {
    pub fn place(id: u64) -> Self {
        TypedOrder { id, state: PhantomData }
    }

    /// `self` を消費する。出荷した後の `Placed` は、もう手元にない。
    ///
    /// ```compile_fail,E0382
    /// use bouquet_domain::order::typestate::TypedOrder;
    ///
    /// let order = TypedOrder::place(1);
    /// let _first = order.ship();
    /// let _second = order.ship();
    /// ```
    pub fn ship(self) -> TypedOrder<Shipped> {
        TypedOrder { id: self.id, state: PhantomData }
    }
}

impl TypedOrder<Shipped> {
    pub fn id(&self) -> u64 {
        self.id
    }
}
// article:end typestate

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_placed_order_ships_once() {
        let shipped = TypedOrder::place(1).ship();
        assert_eq!(shipped.id(), 1);
    }
}
