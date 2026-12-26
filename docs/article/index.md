# 記事

学習用の記事シリーズ一覧です。

記事は各リポジトリで継続的に追加・更新されているため、本文はここに置かず、公開サイトへのリンクのみを掲載しています。

| シリーズ | テーマ | 説明 |
|------|------|------|
| [テスト駆動開発から始めるプログラミング入門](https://k2works.github.io/getting-started-tdd/article/) | TDD を軸にした言語入門 | 共通題材で Red-Green-Refactor を体験し、言語ごとの設計思想を比較できます。 |
| [アルゴリズムからはじめるプログラミング入門](https://k2works.github.io/getting-started-algorithm/article/) | アルゴリズムを軸にした言語入門 | 基本アルゴリズム、配列、探索、スタックとキュー、再帰、ソート、文字列処理、リスト、木構造までを TDD で実装しながら、多言語で比較して学べます。 |
| [デザインパターンからはじめるプログラミング入門](https://k2works.github.io/getting-started-design-pattern/article/) | デザインパターンを軸にした言語入門 | Template Method・Strategy・Observer から Builder・Interpreter までの GoF パターンを TDD で実装しながら、パターンを支える設計原則とともに多言語で比較して学べます。 |
| [機械学習から始めるプログラミング入門](https://k2works.github.io/getting-started-machine-learning/article/getting-start-ml/) | 機械学習を軸にした言語入門 | 機械学習の題材をテストファーストで実装しながら、データ前処理、CI/CD、評価指標、モデル選択、API 設計まで多言語で学べます。 |
| [Grokking Functional Programming](https://k2works.github.io/grokkingfp-excersice/) | 関数型プログラミング | 純粋関数、イミュータブルデータ、Option/Either、IO、並行処理まで体系的に学べます。 |
| [Grokking Concurrency](https://k2works.github.io/grokking-concurrency-exercise/) | 並行処理プログラミング | スレッド、同期、非同期、ノンブロッキング I/O、分散並列処理を多言語で比較できます。 |
| [Grokking Machine Learning](https://k2works.github.io/grokking-machine-learning-excersice/grokking-machine-learning/) | 機械学習 | 線形回帰から決定木、ニューラルネットワーク、SVM、アンサンブル学習まで、機械学習アルゴリズムを Python・Kotlin・F# で自前実装しながら学べます。 |
| [関数型デザイン - 原則、パターン、実践](https://k2works.github.io/functional-desgin-ppp/article/) | 関数型デザインパターン | OOP のデザインパターンを関数型パラダイムでどう表現するかを実践的に学べます。 |
| [From Objects to Functions 演習](https://k2works.github.io/from-objects-to-functions-excersice/article/zettai/) | 関数型アーキテクチャ | To-Do アプリ Zettai を題材に、HTTP、ドメインモデリング、イベントソーシング、関数型エラーハンドリング、ファンクタ・モナドによる射影と永続化までを Kotlin・なでしこ3・Rust で実装しながら学べます。 |
| [実践データベース設計：基幹業務システム編](https://k2works.github.io/practical-database-design/article/) | データベース設計 | 販売管理・財務会計・生産管理の基幹業務システムを題材に、業務フローとデータモデルを体系的に学べます。 |
| [Docker/Kubernetes 実践コンテナ解説](https://k2works.github.io/getting-started-docker-kubernetes/article/) | コンテナ・オーケストレーション | コンテナの基礎から複数コンテナ構成、Kubernetes、継続的デリバリー、ケーススタディまで実践的に学べます。 |
| [花束問題で学ぶ形式手法プログラミング](bouquet-formal-methods/index.md) | 形式手法 | 花束 WEB ショップの受注・在庫・発注・出荷を題材に、Stainless による証明、ScalaCheck、TLA+、SPIN を使い分け、何が保証され何が保証されないかを要求 ID ごとに学べます。連載の本文はこのリポジトリにあります（執筆中。現在は序と第 1〜10 章・付録 A・B。全体レビューへの対応中）。 |
| [花束問題で学ぶ形式手法プログラミング（Kotlin 編）](bouquet-formal-methods-kotlin/index.md) | 形式手法 | 同じ題材を Kotlin で。Stainless の代わりに、型・bmc4j（有界モデル検査）・Kotest・Lincheck を使い、TLA+・SPIN は Scala 編のモデルを共有して、要求 ID ごとに保証の強さを書き分けます（執筆中。現在は序と第 1〜3 章）。 |
| [花束問題で学ぶ形式手法プログラミング（Rust 版）](bouquet-formal-methods-rust/index.md) | 形式手法 | Scala 版と同じ題材を Rust で書き直し、Verus による証明、Kani による有界モデル検査、proptest を使い分けて、何が保証され何が保証されないかを学びます（公開可。序・第 1〜10 章・付録 A・B）。 |
| [花束問題で学ぶ形式手法プログラミング（Souther 編）](bouquet-formal-methods-souther/index.md) | 形式手法 | Scala 版と同じ題材を、業務ルールの言語 Souther で書き、Stainless の証明と、Souther の例と十分性の測定（どの境界を例が踏んでいないか）を比べます（序・第 1〜7 章・付録 A・B）。 |
| [花束問題で学ぶ形式手法プログラミング（三言語比較編）](bouquet-formal-methods-compare/index.md) | 形式手法 | Scala・Kotlin・Rust 編を同じ要求 ID の上で比べます。保証の強さ、実行性能（JMH・Criterion の実測）、メモリ、検証の時間、記述量、並行安全性を測り、最後に 7 軸のレーダーチャートでまとめます（序・第 1〜7 章・付録 A・B）。 |
| [形式手法プログラミング導入ガイド（言語別）](bouquet-formal-methods-guide/index.md) | 形式手法 | 連載の Scala・Kotlin・Rust・Souther の手順と落とし穴を、自分のプロジェクトに導入する人向けに言語別にまとめます（公開可。共通編と、Scala・Kotlin・Rust・Souther の 4 本）。 |
