# Bolt G-B 終了報告：Rust ガイドと Souther ガイド

計画：guide_bolt_gb_plan.md（プロジェクトの共有フォルダ bouquet-formal-methods/。2026-12-26 に本人が「ok」で承認）

## 実施したこと

- rust.md・souther.md を、テンプレートから生成した。コードは実装の `article:begin` 範囲から、件数は G0 の記録から、CI の時間は比較編の保存結果から差し込んでいる
- index.md の表と状態を更新（4 本そろった）。mkdocs のナビと記事目次に追加した

## 実行して確かめたこと

Souther（新しい作業ディレクトリ `/tmp`。リポジトリには入れていない）：

- JDK 25（Temurin 25+36）と `souther` 0.5.1 を、GitHub Release の直 URL から取得した。`souther` の SHA-256 は、Release の `SHA256SUMS` と一致した
- `souther examples ship.sou --strict` は、約 4 秒で通った（十分性 satisfied）。`addDays(-1, …)` を `addDays(1, …)` に変えると、E1905 で止まり終了コード 1。実装を消すと `injected`・`pending 3` で、`--strict` でも落ちなかった
- 最初のコマンドを `examples` にするため、`~/.cache/souther` を先に消して実行した

Rust（新しい Cargo プロジェクト。proptest）：

- `cargo test` は 3 件が通り（初回は約 8 秒）、`checked_sub(1)` を `checked_add(1)` に変えると 3 件とも落ちた。使った Rust は 1.100.1（連載は 1.97.0）
- Verus の GitHub Releases への取得は 403 で、付録 A 落とし穴 1 が再現した（ソースからのビルドは試していない）

## 実行していないこと

- Verus・Kani の実行。rust.md に、連載の保存結果の引用と明記した
- Rust の loom・TLA+・SPIN、Souther の Java 連携。連載の保存結果の引用

## 検査

- `gulp article:check`：6 連載すべて OK
- node のテスト：70 件成功

## 保証されないこと・持ち越し

- 「向く場面」「落とし穴」などの文章は、連載の本文から要約した定性的な記述で、機械検査の対象ではない（G-C の全体レビューで読み直す）
- Rust 1.100.1 と連載の 1.97.0 の差は、proptest の最小例では影響が出なかったが、Verus・Kani では確かめていない
