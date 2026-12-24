---
type: Plan
title: "Bolt H 計画（届け日変更の回数上限 A-35 を 1 回から 3 回へ）"
description: "k2works の回答「届け日変更の回数上限は 3 回」を、実装・検証モデル・連載・報告書へ反映する計画"
tags: [article, bouquet-formal-methods, plan]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-23T10:30:00Z }
sources:
  - resource: bolt_g_report.md
  - resource: ../../design/bouquet/verification_models.md
---

# Bolt H 計画

k2works の回答（2026-12-23。計画は「OK」で承認済み。実装は済み、[終了報告](bolt_h_report.md)）：「届け日変更の回数上限は 3 回にして」。仮定 A-35（暫定 1 回）の**値**を決める依頼と読みました。上限を Decider に移す案 B は含めていません（上限は、引き続き `CommandHandler` が検査します）。承認待ちです。

## 先に測ったこと（この計画の根拠）

`MaxChanges = 3` で TLC を実行しました（別の作業コピー。実装は未変更）。

| 構成 | 結果 | 状態数・時間 |
| :-- | :-- | :-- |
| `Bouquet`（不変条件） | 通る | 15,567 状態（`MaxChanges = 1` と同じ。MaxDay=4 の範囲では、3 回目の変更に届かない） |
| `Bouquet_L`（L-01・L-02） | 通る | 771,651 状態・342 秒（`MaxChanges = 1` は 105,387 状態） |
| `Resend_Guarded` | **AppliedAtMostOnce が破れる** | 23 状態 |
| `Resend_Idem`（commandId の記録あり） | 通る | 25 状態 |
| `Resend_Loose`（記録なし・緩い上限） | 破れる | 24 状態 |

つまり、L-01・L-02 は 3 回でも成り立ちます。一方、第 9 章が「再送は、いまは上限 1 回の守りで偶然防がれている。上限を緩めると守りが外れる」と書いていた場面が、**実際に起きます**。上限 3 回では、同じ変更コマンドの再送を、上限が防いでくれません。守りは、commandId の記録（INV-14。実装の `processed` とテスト済）だけになります。実装は記録を持つので、実装の欠陥ではありませんが、第 9 章の筋書きと、報告書の INV-14 の行が変わります。

## ステップ

- [ ] **H-1 実装**（TDD）：先に A-35 のテスト（「1 回まで」）を「3 回まで（3 回目は成功、4 回目が `ChangeLimitReached(…, 3)`）」に直して Red を確認し、`CommandHandler` の `maxDeliveryChanges` の既定値を 3 にする。ほかのテストが 1 回を前提にしていないかも確かめる
- [ ] **H-2 検証モデル**：`Bouquet.cfg`・`Bouquet_L.cfg`・`Resend_*.cfg` を、実装と同じ `MaxChanges = 3` にする（`Resend_Guarded` は、期待を `pass` から `fail=AppliedAtMostOnce` に変え、「上限の守りだけでは再送を防げない」ことを示す構成にする。`Resend_Loose` は 3 で破れることを確認）。**反例用・代替案の構成（`Alt*`、`*_NoStateCheck` など 14 本）は、`MaxChanges = 1` のまま**にし、「比較しやすいよう 1 回に固定した」と注記する。理由は、状態数と CI の時間（いま 10〜25 分）を増やさないためです。`Bouquet_L` だけで約 6 分増えます
- [ ] **H-3 連載・報告書・設計**：第 6・7・9・10 章、付録、`verification_report.md`（L-01・L-02・INV-14 の行と前提）、`verification_models.md`、仮定一覧（A-35：人の回答済）、ADR 0008 の注記を更新する。第 9 章は、再送の筋書きを「上限が緩んだので、commandId の記録が唯一の守りになった」に書き直す。件数・状態数は、実測し直して記録から差し込む
- [ ] **H-4 要件定義**：`case-study-bouquet-ai-dlc` の要件定義（未確定事項 4）に、A-35 の値の決定（3 回）を追記する（別リポジトリの小さな編集）
- [ ] **H-5 検査・CI・終了報告**：`bouquet:ci`、`article:check`、TLA+ 全構成、SPIN、CI。独立した変異確認（上限の境界）。承認ゲート

## 承認してほしいこと

1. 値は 3 回、上限は `CommandHandler` に置いたまま（案 B にしない）でよいか
2. 検証モデルのうち、`Alt*` と反例用の構成は `MaxChanges = 1` のままにしてよいか（全部 3 にすると、CI が長くなります）
3. `Resend_Guarded` を「破れる」構成に反転して、第 9 章の筋書きを書き直してよいか
