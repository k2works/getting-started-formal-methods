# ADR (Architecture Decision Records)

技術的意思決定を記録した ADR です。

## プロジェクト一覧

| プロジェクト | 概要 | 状況 |
| :--- | :--- | :--- |
| [bouquet](./bouquet/index.md) | 花束問題で学ぶ Scala × 形式手法（受注・在庫・発注・出荷の検証） | 未着手 |

## 補足

- プロジェクトの追加は `apply-docs-structure` スキル（add-project）で行い、この一覧と `docs/index.md` を更新します。
- 実ドキュメントは `adr/<project>/` に置き、プロジェクトの `index.md` で一覧を管理します。
- ADR の作成には `creating-adr` スキルを使用してください。
- テンプレートは [template/ADR.md](../template/ADR.md) です。
