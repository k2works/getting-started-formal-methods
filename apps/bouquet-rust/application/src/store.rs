use vstd::prelude::*;

verus! {

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum AppendError {
    /// 判断のもとにした版（`expected`）と、いまの版（`actual`）が違う
    VersionConflict { expected: usize, actual: usize },
}

// article:begin append-if-version
/// 期待する版が合うときだけ、イベントを追記する（楽観的排他）。版は、ストリームのイベント数。
pub fn append_if_version<T>(events: &mut Vec<T>, expected: usize, new_events: &mut Vec<T>) -> (r: Result<(), AppendError>)
    ensures
        r is Ok <==> old(events)@.len() == expected,
        r is Ok ==> final(events)@ == old(events)@ + old(new_events)@,
        r is Err ==> final(events)@ == old(events)@,
{
    let actual = events.len();
    if actual == expected {
        events.append(new_events);
        Ok(())
    } else {
        Err(AppendError::VersionConflict { expected, actual })
    }
}
// article:end append-if-version

} // verus!

// ---- ここから先は、Verus の外（標準ライブラリの HashMap・Mutex を使う）----

use std::collections::{HashMap, HashSet};
use std::sync::Mutex;

/// ストリームの名前（受注の id）。
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct StreamId(pub u64);

/// コマンドの識別子。呼び出し側が付け、再送でも同じ値にする（INV-14）。
#[derive(Debug, Clone, PartialEq, Eq, Hash)]
pub struct CommandId(pub String);

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum StoreError {
    VersionConflict { expected: usize, actual: usize },
    /// この commandId は、追記に成功したことがある
    DuplicateCommand(CommandId),
}

struct State<E> {
    streams: HashMap<StreamId, Vec<E>>,
    commands: HashSet<CommandId>,
}

// article:begin in-memory-store
/// インメモリのイベントストア。検査と追記を、1 つの `Mutex` の中で 1 回に行う（楽観的排他）。
pub struct InMemoryEventStore<E> {
    state: Mutex<State<E>>,
}

impl<E: Clone> Default for InMemoryEventStore<E> {
    fn default() -> Self {
        Self::new()
    }
}

impl<E: Clone> InMemoryEventStore<E> {
    pub fn new() -> Self {
        InMemoryEventStore { state: Mutex::new(State { streams: HashMap::new(), commands: HashSet::new() }) }
    }

    /// ストリームの版（イベント数）とイベント列。なければ (0, 空)
    pub fn load(&self, stream: StreamId) -> (usize, Vec<E>) {
        let s = self.state.lock().unwrap();
        let events = s.streams.get(&stream).cloned().unwrap_or_default();
        (events.len(), events)
    }

    /// commandId が処理済（追記に成功したことがある）か。判断の前に確かめて、再送を二重に判断しない
    pub fn processed(&self, command_id: &CommandId) -> bool {
        self.state.lock().unwrap().commands.contains(command_id)
    }

    /// 期待する版が合うときだけ追記する。commandId が記録済なら何も書かない。成功したときだけ commandId を記録する
    pub fn append(
        &self,
        command_id: &CommandId,
        stream: StreamId,
        expected: usize,
        mut events: Vec<E>,
    ) -> Result<(), StoreError> {
        let mut s = self.state.lock().unwrap();
        if s.commands.contains(command_id) {
            return Err(StoreError::DuplicateCommand(command_id.clone()));
        }
        let target = s.streams.entry(stream).or_default();
        match append_if_version(target, expected, &mut events) {
            Ok(()) => {
                s.commands.insert(command_id.clone());
                Ok(())
            }
            Err(AppendError::VersionConflict { expected, actual }) => {
                Err(StoreError::VersionConflict { expected, actual })
            }
        }
    }
}
// article:end in-memory-store
