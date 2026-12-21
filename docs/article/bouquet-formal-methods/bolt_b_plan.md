# Bolt B 計画 — 第 2〜3 章（値オブジェクトと Either、Decider と状態遷移）

状態: 草案（承認待ち）。承認するまで、記事・実装には手を付けません。

## 目的と完了条件

第 1 章で作った仕組みの上に、第 2 章と第 3 章を足す。新しい仕組みは作らず、章を足すだけで回ることを確かめる（Bolt A の仮説の検証）。

| 完了条件 | 確かめ方 |
| :-- | :-- |
| 第 2 章・第 3 章がテンプレートから生成される | `gulp article:build` |
| コード・件数・出力が実装・実測と一致する | `gulp article:check` が緑 |
| 各章に「予想する」（答えなし）と「予想の答え合わせ」（実測の出力）がある | 目視 + 出力ファイルが `results/` にある |
| 各章に「Red を見る」小節がある（壊して Stainless の INVALID と反例を実測） | `results/` に実測ファイルがある |
| ナビ・目次・CI が更新される | `mkdocs` の連載部分のビルドが警告なし、PR の CI が緑 |

## 章の中身

### 第 2 章 値オブジェクトと Either（INV-03 の数量が正である範囲）

| 小節 | 内容 | 差し込む実装 |
| :-- | :-- | :-- |
| 地図 | `Quantity`・`ShelfLifeDays` などの型と `from` | `Values.scala` |
| 予想する | `Quantity.from(0)` は何を返すか、`Quantity(0)` と書くと何が起きるか（コンパイル・検証・実行時のどこで）、`scala.util.Either` を使うとどうなるか | — |
| 考え方 | 作れない値を作らない（型の不変条件 `require`）と、外部入力は `from` で `Either` に受ける、の二重の守り（ADR 0002） | — |
| プログラミング | Red: `Quantity(0)` を呼ぶ関数を足すと Stainless が検証エラーにする（実測）。Green: `from` を通す。`Composition` と `scale` の事後条件（行数・総和・単品の並び） | `Values.scala`、`Composition.scala` |
| 予想の答え合わせ | `ValueObjectSpec`・`CompositionSpec` の出力、Stainless の反例 | `results/` |
| 規則で言うと | `stainless.lang.Either`／`stainless.collection.List` と規約の `scala.util.Either`／`List` の違い。境界での変換は証明の外。名前（文字列）は持たない | — |
| 練習問題 | `PurchaseUnit`・`LeadTimeDays`（0 を許す）の `from` を読んで境界を答える、など | — |

### 第 3 章 Decider と状態遷移（INV-03・INV-09）

| 小節 | 内容 | 差し込む実装 |
| :-- | :-- | :-- |
| 地図 | 状態・コマンド・イベント・エラー。状態遷移図（Initial → Placed → Shipped） | `Order.scala` |
| 予想する | 出荷済の受注に `Ship` を送ると何が返るか、`Initial` に `Ship` なら、`evolve` を勝手に呼んだら | — |
| 考え方 | `decide`（判断）と `evolve`（適用）を分け、`evolve` の事前条件を `canApply` にする。汎用 `trait Decider` は事前条件の継承規則と両立しないので具象 `object`（ADR 0003） | — |
| プログラミング | Red: `decide` が `applicable` でないイベントを返す実装にすると INVALID（実測）。Green: `PlaceOrder`・`Ship` の分岐。補題 `onlyPlacedCanShip`・`noReshipRightAfterShip`・`shippedAtMostOnce`（帰納） | `OrderDecider.scala`、`OrderProperties.scala` |
| 予想の答え合わせ | `PlaceOrderSpec`・`ShipOrderSpec`・`OrderPropertySpec` の出力 | `results/` |
| 規則で言うと | 証明が保証すること（遷移の規則、履歴全体で出荷は多くて 1 回）と、保証しないこと（並行する出荷、永続化。第 8・9 章へ） | — |
| 練習問題 | `shipBudget` を壊す、`canApply` を緩める、など | — |

## 設計の判断（承認してほしい）

1. **`ChangeDeliveryDate`（届け日変更）は第 3 章では扱わない。** 実装の `OrderDecider` には Bolt 6 で入った分岐が混ざっている。第 3 章では `decide` の全体を載せ、届け日変更の分岐は「第 6 章で扱う」と明記する。読者が混乱しないよう、`canApply` の `DeliveryDateChanged` の行も同じ注記を付ける（実装は変えない）
2. **第 2 章は `Quantity` を中心にし、`Composition` は事後条件の例として載せる。** 商品構成の全部（重複検査など）は載せず、`scale` の事後条件（行数・総和）だけを深掘りする。第 1 章の 1 章 1〜2 概念の方針を守る
3. **Red の実測は各章 1〜2 件。** 反例の値は実測してから記事に載せる。練習問題の答えに実測していない値は書かない
4. **実装への `article:begin/end` コメントの追加は、構造変更として別コミットにする。** 動作は変えない。scalafmt と Stainless・テストが変わらないことを確認する
5. **記録ファイルは Bolt B でも手元で更新する。** Bolt C の前に、CI から更新する仕組みを決める（Bolt A の申し送り）

## ステップ計画

| # | ステップ | 結果 | 承認ゲート |
| :-- | :-- | :-- | :-- |
| 0 | 環境を整え、`sbt domain/compile domainTest/test` で現状（428・95）を再確認 | 実測 | |
| 1 | 第 2 章の Red を実測（`Quantity(0)` を呼ぶ関数で Stainless の出力を取る）、`ValueObjectSpec`・`CompositionSpec` の出力を取る | `results/*.txt` | |
| 2 | 実装に `article:` コメントを足す（構造変更のコミット） | scalafmt・Stainless・テストが変わらない | |
| 3 | 第 2 章を書く（型どおり。予想の答えは書かない） | `chapter-02.md` | 内容 |
| 4 | 第 3 章の Red を実測（`decide` が `applicable` でないイベントを返す）、テストの出力を取る | `results/*.txt` | |
| 5 | 第 3 章を書く | `chapter-03.md` | 内容 |
| 6 | 目次・ナビ・outline の状態を更新。`article:check`・連載部分のサイトビルド・CI | 警告なし・CI 緑 | |
| 7 | 新規に複製して第 2・3 章の手順を実行 | 一致 | |
| 8 | 終了報告（仮説の答え、差分、学び、Bolt C への申し送り） | `bolt_b_report.md` | 承認ゲート |

コミットは「実装（コメント）」「記事」「目次・ナビ」「終了報告」に分ける。

## 仮定（暫定。承認時に直してください）

| ID | 仮定 | 理由 |
| :-- | :-- | :-- |
| P-7 | 第 2 章 500 行以内、第 3 章 600 行以内 | スキルの目安 |
| P-8 | 第 2 章の練習問題は 3 問、第 3 章は 3 問。解答は折りたたみ | 第 1 章と同じ |
| P-9 | 図は PlantUML（状態遷移図、型の境界）。描画はこの環境では確認できない | 第 1 章と同じ |
| P-10 | 版・コマンドは第 1 章の準備に書いたものと同じ。章ごとに繰り返さない | 重複を避ける |

## リスク

| ID | リスク | 対応 |
| :-- | :-- | :-- |
| R-B1 | `OrderDecider` を引用するときに Bolt 6 の分岐が混ざる | 判断 1 の注記。実装は変えない |
| R-B2 | 帰納の補題（`shippedAtMostOnce`）は 1 章の初学者には重い | 「予想する」で結論を先に当てさせ、補題の中身は構造（再帰で `Nil` と `Cons`）だけを説明する。詳細は第 4 章の補題の分割で再び扱う |
| R-B3 | Red の実測で、想定と違う出力（検証でなくコンパイルエラーなど）になる | 実測した出力をそのまま載せ、予想の答えに反映する |
