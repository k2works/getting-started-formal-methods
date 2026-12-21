---
type: Design
title: "Event Sourcing・CQRS の設計（application モジュール）"
description: "ストリームの切り方、EventStore の trait、コマンドハンドラの流れ、冪等性、Read Model と、domain の型との対応。"
tags: [design, event-sourcing, cqrs, bolt-7]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-21T03:30:00Z }
sources:
  - resource: ../../development/bouquet/bolt_7_plan.md
  - resource: ../../adr/bouquet/0008-delivery-change-and-exclusion.md
  - resource: ../../adr/bouquet/0009-cross-stream-optimistic-append.md
  - resource: ../../adr/bouquet/0010-application-module-build.md
---

# Event Sourcing・CQRS の設計

純粋な Decider（`domain`）を、イベントの列として保存・復元し、並行して使う殻が `application` です。業務ルールは Decider にだけあり、殻は「読む → 判断 → 追記」の順序とバージョンの扱いだけを持ちます。

## ストリーム

| ストリーム | 内容 | domain の型 |
| :--- | :--- | :--- |
| `order-<受注 ID>` | 1 受注の履歴 | `OrderEvent`（`OrderDecider`） |
| `stock-<単品 ID>` | 1 単品の全ロットの履歴（仮定 A-37：単品ごとに 1 本） | `InventoryEvent`（`InventoryDecider`） |

バージョンは、そのストリームのイベント数（追記後の長さ）。存在しないストリームは 0。

## EventStore

```scala
trait EventStore:
  def load(stream: StreamId): IO[(Version, List[StoredEvent])]
  /** appends のすべてのストリームの期待バージョンが一致するときだけ、まとめて追記する（ADR 0009） */
  def append(commandId: CommandId, appends: List[Append]): IO[Either[AppendError, Unit]]
```

`AppendError` は `VersionConflict(stream, expected, actual)` と `DuplicateCommand(commandId)`。`commandId` が記録済なら何も書かない（INV-14）。インメモリ実装は 1 つの `Ref` を `modify` で更新し、検査と追記を分けない。

## コマンドハンドラ

```plantuml
@startuml
title 受注の追加（届け日変更も同じ形）
participant 呼び出し側 as C
participant CommandHandler as H
participant EventStore as S
participant "Decider（純粋）" as D
C -> H : placeOrder(commandId, cmd)
H -> S : load(order-1), load(stock-A), load(stock-B)
S --> H : (version, events) ×3
H -> D : 畳み込み → decide(Order), decide(Allocate A), decide(Allocate B)
D --> H : イベントまたはエラー
H -> S : append(commandId, [order-1@v0, stock-A@vA, stock-B@vB])
alt すべてのバージョンが一致
  S --> H : Right
else どれかが違う
  S --> H : VersionConflict
  H -> H : 再読み込みして再試行（最大 3 回）
end
H --> C : 結果
@enduml
```

在庫が足りないかどうかは、各単品の `InventoryDecider.decide(Allocate)` が `Left(InsufficientStock)` を返すかで決まる。受注の `ChangeDeliveryDate.stockEnough` は、全単品の `Allocate` が `Right` かどうかで導出する。

## 冪等性（INV-14）

- 採用した（成功した）コマンドの `commandId` を記録する。同じ `commandId` の再送は `DuplicateCommand` を返し、何も追記しない
- 拒否されたコマンドは何も書かないので、再送しても副作用が無い。仮定 A-39 の「最初のエラーを返す」は、状態が変わっていれば別のエラーになりうる点だけ緩める

## Read Model

| ビュー | 作り方 | 検証 |
| :--- | :--- | :--- |
| `OrderView`（受注 ID → `OrderState`） | `OrderDecider.evolve` の畳み込み | INV-13 |
| `StockView`（単品 ID → `Stock`、予定在庫） | `InventoryDecider.evolve` の畳み込みと `Projection.projectedStock` | INV-13・12 |

畳み込みは純粋関数（`replay` と同じ結果になること）。購読して更新する殻は `fs2.Stream`。

## 範囲と限界

- 届け日変更で旧引当を解放しない（仮定 A-44。domain に解放のイベントが無い）
- 出荷による消費（`StockConsumed`）は第 11 週のステップ 6 で domain に足す
- 発注ストリーム（`purchase`）は Read Model の入荷予定に使うときに足す（任意）
