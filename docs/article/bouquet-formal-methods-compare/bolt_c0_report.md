---
type: Report
title: "Bolt C0 報告書（三言語比較編・実測の準備）"
description: "W1 の三言語ベンチの骨組み、出力ハッシュの一致、発見（Scala の再帰・ensuring）、決めてほしいこと"
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-24T12:15:00Z }
---

# Bolt C0 報告書

計画: [三言語比較記事の執筆計画](https://github.com/k2works/getting-started-formal-methods)（プロジェクトの共有フォルダ `comparison_article_plan.md`）、Bolt C0 計画（同 `comparison_bolt_c0_plan.md`）。**数値の主張はしていません。** 下の短い試行の数字は、動作確認であり、比較の根拠にしません。

## できたこと

| 項目 | 結果 |
| :-- | :-- |
| 共通入力の生成器 | `ops/scripts/benchmark/`（固定シード、node テスト 5 件）。`apps/benchmark-data/expected.json` に、規模ごとの入力・期待出力のハッシュ |
| Rust のベンチ | `apps/benchmark-rust`（Criterion 0.5）。出力ハッシュ一致: 10・1,000・10,000・100,000 |
| Kotlin のベンチ | `apps/benchmark-kotlin`（kotlinx-benchmark 0.6.0 = JMH）。出力ハッシュ一致: 10・1,000・10,000・100,000 |
| Scala のベンチ | `apps/benchmark-scala`（sbt-jmh 0.4.8）。出力ハッシュ一致: 10・1,000・10,000。**100,000 は不可**（下記） |
| 検査 | `gulp article:check --series=compare`（記録・リンク・生成物）。既存の 4 連載の検査は、すべて OK のまま |
| Mermaid `radar-beta` | 公開基盤と同じ `mermaid@11.17.2` で描画できた（下記） |

三言語のテストは、期待ハッシュと一致したあとに `[W1 hash match] <言語> n=<規模>` を出し、記録（`bouquet-compare.json`）はその行から作る。

## 計画からの変更：ベンチは既存の実装の外の別ビルド

計画では「各 `apps/*/` に benchmark モジュールを追加」でした。実際に追加してみると、`apps/bouquet-kotlin`・`apps/bouquet-rust` の記事の記録が、ソースのハッシュの不一致（「記録ファイルが古い」）で失敗しました。記録の更新には Verus・Kani・bmc4j の全実行が要り、ここでは実行できません。そこで、ベンチを **`apps/benchmark-{scala,kotlin,rust}` の別ビルド**にし、既存の実装を `includeBuild`（Gradle）・`ProjectRef`（sbt）・path 依存（Cargo）で取り込む形にしました。既存の 3 つの実装は 1 行も変えていません。

## 発見 1：Scala 版の `allocate` は、規模に対して急に遅くなる

| 規模 | Scala の W1（短い試行） | 備考 |
| :-- | :-- | :-- |
| 10 | 約 27 万 ops/s | |
| 1,000 | 約 17.5 ops/s（1 回 57 ms 前後） | Kotlin の同規模（約 12 µs）の数千倍 |
| 10,000 | 約 7〜9 秒（1 回の実行） | 1,000 の約 120 倍 |
| 100,000 | 10 分以上かかっても終わらず打ち切り | 標準のスタックでは `StackOverflowError`（再帰の深さ） |

規模を 10 倍にして約 100 倍なので、2 乗の増え方です。**仮説（未確認）**：`allocate` の `.ensuring(...)` は、Stainless の証明のためのものですが、通常の Scala としてコンパイルすると**実行時にも評価**されます。`ensuring` の中の `totalOf`・`usableAvailable`・`unusable`・`sumPicks` は、リストを最後までたどるので、再帰の段ごとにリスト全体をたどると 2 乗になります。再帰が深くなる点（スタック）は、`List` の再帰で書いた設計そのものの結果です。

これは、計画の公平性ルール 3.4 の 2「証明用の記述が実行性能に影響しないことを確認する」が、**Scala では成り立たない**ことを意味します。Rust（Verus の ghost は消える）と、Kotlin（`require` は実行時に残るが軽い）と、扱いが違います。

## 発見 2：公平さに効く差（C-A で扱う）

- Rust のベンチは、`&mut Vec<Lot>` を受けるので、**入力の複製（clone）が計測区間に入っている**。JVM 側は、結果の新しいリストを作る。どちらも「その言語の自然な形」だが、記事には書く
- Kotlin の `Allocation.allocate` は `require` で事前条件（`need <= usableAvailable`）を毎回確かめる（1 回余分にたどる）。Rust の `allocate` は、事前条件が Verus の `requires`（実行時には消える）
- Scala と Kotlin は、同じ JVM でも、`BigInt`（Scala）と `Long`（Kotlin）で数値の表現が違う（Scala 版の仕様は `BigInt`）

## `radar-beta` の確認

`npm pack mermaid@11.17.2` で取った `mermaid.min.js`（mkdocs が読むのと同じ版）を、Chromium（Playwright）で開いて描画しました。確認できたこと：

- `radar-beta` は 7 軸・3 系列で描ける
- 既定では曲線で描かれ、値の間が膨らむ。`%%{init: {"radar": {"curveTension": 0}}}%%` と `graticule polygon` で、直線の多角形になる。**C-D ではこの 2 つを使う**
- 既定の色は、Kotlin と Rust が黄と黄緑で見分けにくい。C-D で、テーマの色を指定する
- CDN（jsdelivr）は、このクラウドから開けないので、npm の配布物で確かめた。mkdocs のサイト上での描画は、未確認（同じ版の同じファイル）

## 環境（再現のために）

- sbt は、GitHub のリリースの `sbt-1.11.7.tgz` を展開して使い、`apps/bouquet/project/build.properties` の 1.13.2 を取得（`~/.sbt/repositories` に Maven Central のミラー、`-Dsbt.override.build.repos=true`）。`npx gulp stainless:setup` で sbt-stainless を取得
- Gradle は、`~/.gradle/init.d` にミラーの設定（Kotlin 編の記録と同じ）
- Criterion は 0.5 を使った（crates.io には 0.8.2 もある。C-A で上げるか決める）

## 決めてほしいこと（C-A の前）

1. **Scala の W1 をどう測るか。** (a) 公開済みのコードをそのまま測る（`ensuring` が実行時に走る。規模は 10・1,000・10,000 まで。「証明つきコードを実行したときの代価」として記事に書く）、(b) 加えて `ensuring` を外した（同じアルゴリズムの）別実装も測る（「証明を消した Scala」。公開済みのコードは変えず、ベンチ側に置く）。推奨は (a)＋(b)。(b) は、Scala の言語・JVM としての速さを見るために要る
2. **Rust の clone を計測区間から外すか**（`iter_batched`）。推奨は、外した値と外さない値の両方を載せる
3. 試行の回数・時間（C-A の計測計画）と、**採点式の承認（C-A の計測を始める前）**

## 次

C-A：W2〜W4 の入力と実装、計測計画の承認、検証コスト（B）の測定。C0 では、W2〜W5 と CI（ベンチ用ジョブ）は作っていません。
