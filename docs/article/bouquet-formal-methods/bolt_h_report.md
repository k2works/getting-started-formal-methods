---
type: Report
title: "Bolt H 終了報告（届け日変更の回数上限 A-35 を 1 回から 3 回へ）"
description: "上限を 3 回にした実装・検証モデル・連載・報告書の更新と、計画から変えた 1 点。承認ゲート待ち"
tags: [article, bouquet-formal-methods, report]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-23T11:00:00Z }
sources:
  - resource: bolt_h_plan.md
---

# Bolt H 終了報告

計画（[bolt_h_plan.md](bolt_h_plan.md)）の 3 点は、k2works が 2026-12-23 に「OK」で承認しました。このあと承認ゲートが必要です。

## 結果

| ステップ | 結果 | 確かめたこと |
| :-- | :-- | :-- |
| H-1 実装 | 完了 | A-35 のテストを「3 回目は成功、4 回目が `ChangeLimitReached(…, 3)`」に直して Red を確認し、`CommandHandler` の既定値を 3 にして Green（`application` 39 件）。上限の判定を `>=` から `>` に変える変異で、このテストが落ちる |
| H-2 検証モデル | 完了 | `Bouquet`（15,567 状態）、`Bouquet_L`（L-01・L-02。771,651 状態、約 6 分）、`Resend_Loose`・`Resend_Idem` を `MaxChanges = 3` で確認。反例用・代替案の 14 構成は 1 回のまま |
| H-3 連載・報告書・設計 | 完了 | 第 7・9・10 章、検証報告書（INV-14 の行・未確定事項 4）、`verification_models.md`、仮定一覧、aidlc の要約を更新。第 7・9 章の保存出力（`Bouquet_L`、`Resend_Loose`・`Resend_Idem`）を取り直した |
| H-4 要件定義 | PR を置いた | `case-study-bouquet-ai-dlc` の PR 3（未確定事項 4 に、3 回の決定を追記）。マージは別の確認を待つ |

## 計画から変えた点

計画では `Resend_Guarded` を「破れる」構成に反転する予定でしたが、実際にやってみると `Resend_Guarded`（記録なし）と `Resend_Loose`（記録なし）が、上限 3 回では**同じモデル**になり、構成が重複しました。そこで、`Resend_Guarded` は「上限が 1 回だったときの想定（通る）」のまま残し、現在の 3 回は `Resend_Loose`（破れる）と `Resend_Idem`（記録ありで通る）で示しました。第 9 章の筋書きは、計画どおり「上限が 1 回のうちは偶然防がれていた。3 回にした現在は、commandId の記録が唯一の守り」に書き直しています。

## 確認の状況

- ローカル：scalafmt・Stainless 428/428・`domainTest` 97・`application` 39・`article:check`・`article:verify-log`
- TLA+ 全構成の通し実行と CI は、このコミットで確認します（`Bouquet_L` が約 6 分増えるので、CI の `tla` は長くなります）

## 残したこと

- 上限の検査は `CommandHandler` のままで、Stainless の証明の外です
- 要件定義（別リポジトリ）の PR 3 は、承認ゲートのあとで確認します

## 承認してほしいこと

1. H-1〜H-3 の内容と、`Resend_Guarded` を 1 回の想定のまま残した点でよいか
2. 要件定義の PR 3 をマージしてよいか
