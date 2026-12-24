---
type: Report
title: "Bolt R0 終了報告（Rust 版連載: ツール実測スパイク）"
description: "Verus・Kani・proptest・cargo-mutants・loom を実際に動かした記録。INV-02 で通した"
tags: [article, bouquet-formal-methods-rust, report]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T01:10:00Z }
---

# Bolt R0 終了報告

計画（承認済み）の R0。INV-02「出荷日は届け日の前日」を、各ツールで実測した。環境は Linux 4 コア、`rustc 1.97.0`、2026-12-24 実施。**すべて実行して得た値**で、推測は「未確認」と書く。

## 結果

| ツール | 版 | 入手 | 結果 |
| :-- | :-- | :-- | :-- |
| proptest | 1.12.0 | crates.io | 通る（`i64` 全域の性質 + 6/10→6/9 の例）。`cargo test` 約 8 秒（初回ビルド込み） |
| Kani | kani-verifier 0.69.0 | `cargo install --locked`（約 4 秒）→ `cargo kani setup`（約 18 秒。ツールチェーン beta-2026-12-22 を自動導入） | `ship_date` の 5 検査すべて成功、検証時間 0.06 秒。`checked_sub` を `- 1` に変異させると **オーバーフローを検出**（FAILURE） |
| Verus | main の zip（commit は zip のため未記録。ビルド後の版表示は未確認）。ソースから `cargo make build` | **GitHub Releases は 403（プロキシ）**。`codeload.github.com` のソース zip は取得可。Z3 4.16.0 は PyPI の `z3-solver==4.16.0.0` から `z3` 実行ファイルを借用。`rust-toolchain.toml` の 1.100.1 は rustup が自動導入。ビルドは `git` リポジトリが要る（zip には `.git` がなく、`git init` + commit が必要） | ビルド約 7.5 分（1 回失敗後の再実行分）。`ship_date` は **2 verified, 0 errors**（約 0.9 秒）。`requires` を外すと `possible arithmetic underflow/overflow`、`ensures` を誤ると `postcondition not satisfied` |
| cargo-mutants | 27.1.0 | `cargo install --locked`（約 55 秒） | 3 件中 1 件を検出、1 件は unviable、1 件は **見逃し**。見逃しは `#[cfg(kani)]` の証明関数を変異させたもの（コンパイルされないので意味がない。章では `#[mutants::skip]` か `--exclude-re` で除く） |
| loom | 0.7.x | crates.io | 排他なしの check-then-act は **二重引当を検出**（`double allocation`）、`Mutex` で囲むと全インターリーブで通る。約 6 秒 |

## 第 1 章への含意（Scala 版との違い）

- **最初の違いは整数**。Scala 版は `BigInt` だったが、Rust の `i64` は `i64::MIN` で 1 日戻せない。Verus は `requires` を求め、Kani は `checked_sub` を外すとオーバーフローを見つける。第 1 章の「予想する」に使える（6/10 → 6/9、では `i64::MIN` は？）
- Kani と Verus は同じ性質を別の言い方で保証する（Kani: `i64` 全域を網羅、証明時間 0.06 秒。Verus: 前提条件つきの証明）。第 6 章で比べる材料になる
- **loom の最小例が第 8 章の骨格になる**（型は `Mutex` なしのデータ競合を許さないが、原子操作の check-then-act という論理の競合は書ける）

## 計画との差・リスクの更新

- **Verus は配布バイナリで入れられない**（このクラウド環境では）。ソースからのビルドが 7〜8 分、`git` 必須、Z3 の入手経路に注意。付録 A の素材にする。CI では、ビルドをキャッシュするか、`cargo install` できる `cargo-verus`（crates.io にある。**未試行**）を試す
- Verus のバージョンは「main の日付」になる。連載には、使った commit か日付を固定して書く必要がある（zip 取得では commit を記録できなかったので、R-A で `git clone` 相当の取得か、crates.io の `vstd` 版を記録に残す方法を決める）
- Prusti・Creusot は未調査（序で名前を挙げるだけにする方針のまま）

## 再現手順

`apps/bouquet-rust/`: `cargo test` / `cargo kani` / `cargo mutants`。Verus の例は `apps/bouquet-rust/verus-spike/ship.rs`（`verus ship.rs`）。反例用の 2 つ（`*.rs.txt`）は `requires` 無し・`ensures` 誤り。

## 承認してほしいこと

1. R0 の結果で、計画の章構成は変えずに R-A（骨組み・序・第 1 章）へ進んでよいか
2. Verus の入手方法（上記リスク）の決め方は、R-A の計画で提案する、でよいか
