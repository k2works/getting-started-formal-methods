# 参照ガイド（aidlc-shared）

このステーションで判断に迷ったら、下のガイドの該当章を読んでから決める。
ガイドは全文をこのファイルに載せず、場所と要旨だけを示す。全文は `knowledge/documents/` にある。

## AI-DLC 用語集

- 場所: `aidlc/spaces/default/knowledge/documents/booster/AI-DLC用語集.md`
- 使いどころ: Intent・Unit・Bolt などの用語をこの定義で使う
- 要旨: AI-DLC（AI-Driven Development Lifecycle）の用語を、方法論の基本概念・成果物・フェーズと儀式・計画と見積もり・実装とテスト・参照実装（aidlc-workflows）の区分で定義し、XP・Scrum の用語との対応と、本プロジェクトの AI-DLC 版ガイドでの参照先を示す。

## 開発ガイド（AI-DLC 版）

- 場所: `aidlc/spaces/default/knowledge/documents/booster/開発ガイド_AI-DLC版.md`
- 使いどころ: 活動ごとに AI が生成するものと人が検証するものの対応
- 要旨: 開発ガイド（XP 版）の開発ライフサイクル（分析・開発・運用・構築・配置）を AI-DLC のフェーズ（Ideation・Inception・Construction・Operation）で読み替えた入口ドキュメント。各活動で AI が何を生成し人が何を検証するかを示し、AI-DLC 版の各ガイド（リリース・イテレーション計画、ユースケース作成、コーディングとテスト）と XP 版のガイドへの参照をまとめる。

## 花束問題の知識（bouquet）

Bolt 1〜7 の決定事項。ガイドではなくこのプロジェクト固有の記録なので、booster の更新では上書きしない。迷ったら正本（`docs/`）を読む。

- 設計判断（ADR 0001〜0010 の要旨）: `aidlc/spaces/default/knowledge/documents/bouquet/設計判断_ADR要旨.md`
- 仮定（A-1〜A-46 の現状）: `aidlc/spaces/default/knowledge/documents/bouquet/仮定一覧_A-1_A-46.md`
- 検証結果の要約（要求 ID・反例・未検証範囲）: `aidlc/spaces/default/knowledge/documents/bouquet/検証結果の要約.md`
- 学びとガードレール: `aidlc/spaces/default/knowledge/documents/bouquet/学びとガードレール.md`
