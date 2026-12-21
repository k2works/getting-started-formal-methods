# bouquet — 開発

bouquet プロジェクトの開発ドキュメントです。

## ドキュメント一覧

### リリース計画

| ドキュメント | 概要 | 状況 |
| :--- | :--- | :--- |
| [学習・開発計画](learning_development_plan.md) | 12 週間の学習テーマ、Unit 分解と依存 DAG、Bolt 計画、不変条件と検証計画（リリース計画を兼ねる） | ドラフト |
| 開発戦略 | 局面別の TDD アプローチ、ウォーキングスケルトン、デモ項目 | 未作成 |

### Bolt 計画

Bolt がイテレーションに当たります。Bolt はUnit（または依存でつながった小グループ）に対してステージ 3.1〜3.5 を一巡させる構築の 1 回で、Unit ごとのステップ計画は Bolt の計画に Unit の節として書きます。ふりかえりは各 Bolt の終了報告に含めます。

| Bolt | 含める Unit | 計画 | 終了報告 | 週 | 状態 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Bolt 1 | `unit-order`（出荷日算出、ウォーキングスケルトン） | [bolt_1_plan.md](bolt_1_plan.md) | [bolt_1_report.md](bolt_1_report.md) | 1 | 完了 |
| Bolt 2 | `unit-product` | [bolt_2_plan.md](bolt_2_plan.md) | [bolt_2_report.md](bolt_2_report.md) | 2 | 完了 |
| Bolt 3 | `unit-order`（受注の Decider） | [bolt_3_plan.md](bolt_3_plan.md) | [bolt_3_report.md](bolt_3_report.md) | 3–4 | 完了 |
| Bolt 4 | `unit-inventory`（ロット在庫・引当） | [bolt_4_plan.md](bolt_4_plan.md) | [bolt_4_report.md](bolt_4_report.md) | 5–6 | 完了 |
| Bolt 5 | `unit-purchase`（発注・入荷） | [bolt_5_plan.md](bolt_5_plan.md) | [bolt_5_report.md](bolt_5_report.md) | 7 | 完了 |
| Bolt 6 | `unit-shipment`・`unit-delivery-change`（TLA+・SPIN） | [bolt_6_plan.md](bolt_6_plan.md) | [bolt_6_report.md](bolt_6_report.md) | 8–9 | 完了 |
| Bolt 7 | 横断（Event Sourcing・楽観的排他・検証報告書） | [bolt_7_plan.md](bolt_7_plan.md) | [bolt_7_report.md](bolt_7_report.md) | 10–12 | 承認ゲート待ち |

Bolt を始めるときに計画の列を更新します。

### 進捗サマリー

| 週 | 計画 SP | 実績 SP | 達成率 |
| :--- | ---: | ---: | ---: |
| **累計** | **0** | **0** | **-** |

### フェーズ進捗

| フェーズ | 内容 | SP | 完了 SP | 状態 |
| :--- | :--- | ---: | ---: | :--- |

### リリース完了報告書

| リリース | 報告書 | 状態 |
| :--- | :--- | :--- |

## 補足

- 実ドキュメントを追加したら、この一覧を更新します。
- 週の実績はリリース計画の進捗状況を正とします。
