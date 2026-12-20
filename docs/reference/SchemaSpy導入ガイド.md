---
type: Reference
title: "SchemaSpy導入ガイド"
description: "使い捨ての DB にマイグレーションを当てて SchemaSpy で ER 図と表定義を生成する導入手順（Compose の構成、実行の流れ、空振りを防ぐ検査、表と列の説明、CI と公開、つまずきどころ）をまとめた導入ガイド。"
tags: [reference]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-14T00:00:00Z }
---

# SchemaSpy 導入ガイド

## 1. 目的と対象

[SchemaSpy](https://schemaspy.org/) は、データベースのメタデータを読み取って、ER 図と表定義を HTML で生成するツールです。手で描いた ER 図と違い、実際のスキーマとのずれが起きません。

- **対象**: リレーショナル DB のスキーマをマイグレーションツールで管理している開発チーム
- **前提**: Docker と Docker Compose が使えること（Java や Graphviz を手元に入れる必要はありません）
- **本書の構成例**: PostgreSQL 18、Flyway 12.4.0、SchemaSpy 7.0.2

生成されるもの（入口は `index.html`）は次のとおりです。

- 表と列の一覧（型、NULL の可否、既定値、説明）
- 主キー・外部キー・制約・インデックス
- スキーマ全体と表ごとの ER 図
- ルーチン（関数・プロシージャ）
- 設計上の注意点（Anomalies。主キーのない表など）

## 2. 基本の考え方

**使い捨ての DB に、アプリと同じマイグレーションを当ててから読み取ります。**

```plantuml
@startuml
start
:空の DB を起動する;
:アプリと同じマイグレーションを当てる;
:対象の表があることを確かめる;
:SchemaSpy で HTML を生成する;
:DB を破棄する;
stop
@enduml
```

- 生成物はリポジトリのマイグレーションだけから決まります。手元の DB の状態に左右されません
- 共有環境や本番の DB に接続しないので、認証情報が要りません
- CI でも同じ手順で作れます

## 3. 導入ステップ

### 3.1 Compose ファイルを用意する

アプリのディレクトリに `docker-compose.schemaspy.yml` を置きます。

```yaml
name: myapp-schemaspy

services:
  postgres:
    image: postgres:18
    environment:
      POSTGRES_DB: myapp
      POSTGRES_USER: myapp
      POSTGRES_PASSWORD: myapp   # 使い捨ての DB 専用。実際の環境の値は使わない
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U myapp -d myapp"]
      interval: 2s
      timeout: 5s
      retries: 30

  flyway:
    image: flyway/flyway:12.4.0
    volumes:
      - ./src/main/resources/db/migration:/flyway/sql:ro
    command: >-
      -url=jdbc:postgresql://postgres:5432/myapp
      -user=myapp -password=myapp
      -locations=filesystem:/flyway/sql
      migrate
    depends_on:
      postgres:
        condition: service_healthy

  schemaspy:
    image: schemaspy/schemaspy:7.0.2
    user: root                   # CI の作業ディレクトリに書けるようにする
    volumes:
      - ./build/schemaspy:/output
    command: >-
      -t pgsql11 -host postgres -port 5432 -db myapp
      -u myapp -p myapp
      -schemas public
      -vizjs
    depends_on:
      postgres:
        condition: service_healthy
```

| 設定 | 意味 |
| :--- | :--- |
| `-t pgsql11` | DB の種類。PostgreSQL 11 以降はこの値を使う |
| `-schemas` | 対象のスキーマ。複数あるときはカンマで区切って全部を書く |
| `-vizjs` | 同梱の viz.js で図を描く |
| `healthcheck` | DB が接続を受けられるようになってから後続を動かす |

マイグレーションの版・置き場所・プレースホルダーは、アプリの設定とそろえます。そろっていないと、アプリと違うスキーマの図になります。

### 3.2 実行する

```bash
C="docker compose -f docker-compose.schemaspy.yml"

rm -rf build/schemaspy                 # 前回の生成物を消す
$C up -d --wait postgres
$C run --rm flyway
$C run --rm schemaspy
$C rm -fsv postgres                    # ボリュームごと破棄する
```

出力の入口は `build/schemaspy/index.html` で、表定義と図はスキーマ名のディレクトリ（`public/` など）に出ます。業務の表と Flyway の履歴の表（`flyway_schema_history`）を同じスキーマに置くと、履歴の表も図に出ます。

手順はタスクランナー（Gulp、Gradle、Make など）の 1 つのコマンドにまとめ、失敗しても DB を破棄するようにします。

### 3.3 空振りと対象の漏れを検査する

次の 2 つは、エラーにならずに中身の欠けた図ができます。マイグレーションの後、SchemaSpy の前に検査してください。

**表が 1 つもない。** マイグレーションの置き場所の指定を誤ると起きます。

```sql
SELECT count(*) FROM information_schema.tables WHERE table_schema IN ('public');
```

**対象の一覧にないスキーマがある。** スキーマを足したのに `-schemas` に足し忘れると起きます。次の結果と `-schemas` を突き合わせ、差があれば失敗させます。

```sql
SELECT nspname FROM pg_namespace
WHERE nspname <> 'information_schema' AND left(nspname, 3) <> 'pg_'
ORDER BY nspname;
```

`public` にマイグレーションの履歴だけを置く構成では、`public` を除いて比べます。スキーマの一覧は 1 か所に書き、Compose へは環境変数で渡すと食い違いを防げます。

```yaml
      -schemas ${SCHEMASPY_SCHEMAS:?対象のスキーマを指定してください}
```

### 3.4 表と列の説明を書く

SchemaSpy は DB のコメントを読みます。説明はマイグレーションに書きます。

```sql
COMMENT ON TABLE orders IS '注文。顧客が確定した購入の単位';
COMMENT ON COLUMN orders.ordered_at IS '注文を確定した日時';
```

コードと同じ用語を使うと、設計の用語と物理名の対応が図の上で分かります。

### 3.5 外部キーのない関連を扱う

SchemaSpy が確実に線を引けるのは外部キーです。集約の境界やスキーマをまたぐ参照に外部キーを置かない設計では、関連が図に出ないか、列名からの推定（implied relationships）になります。

意図した設計なら、そのままで構いません。図に示したい場合は、SchemaSpy のメタデータ（XML。`-meta` で指定）に関連を書きます。図のためだけに外部キーを足さないでください。

## 4. CI と公開

生成物はコミットせず、CI で毎回作ります。Docker が使える実行環境（GitHub Actions の `ubuntu-latest` など）なら、手元と同じ手順で動きます。

```yaml
- name: ER 図を生成する
  run: |
    C="docker compose -f docker-compose.schemaspy.yml"
    $C up -d --wait postgres
    $C run --rm flyway
    $C run --rm schemaspy

- name: ER 図を保存する
  uses: actions/upload-artifact@v4
  with:
    name: schemaspy
    path: build/schemaspy/
```

ドキュメントサイトに載せる場合は、次のようにします。

1. サイトのビルドの前に生成します
2. 出力をサイトの静的ファイルの置き場所にします（`volumes` の左側を変えます）
3. サイトのナビゲーションから `index.html` にリンクします
4. 出力先を `.gitignore` に追加します

公開先に表定義を見せてよいかを、公開の前に確認してください。

## 5. 使いどころ

- **定期的な見直し**: データモデル設計の ER 図と、生成した ER 図を見比べる
- **スキーマ変更のレビュー**: 表・列・制約・インデックスが意図どおりかを確かめる
- **用語の確認**: 説明のない表と列を探す
- **設計の注意点**: Anomalies の指摘を確認し、直すか理由を残す

コードの構造や用語は [JIG](./JIG導入ガイド.md) で生成します。SchemaSpy はスキーマを、JIG はコードを担当します。

## 6. つまずきどころ

| 症状 | 原因 | 対処 |
| :--- | :--- | :--- |
| 図が空、または表が足りない | 対象のスキーマの指定漏れ、マイグレーションの未適用 | 3.3 節の検査を入れる |
| 出力先に書けない | コンテナの利用者に権限がない | `user: root` を指定する |
| DB への接続に失敗する | DB の起動前に接続している | `healthcheck` と `service_healthy` を指定する |
| 古い表が残る | 前回の DB や生成物が残っている | DB をボリュームごと破棄し、出力先を消してから作る |
| 表の間に線がない | 外部キーがない | 3.5 節を参照 |
| アプリと図が違う | マイグレーションの版や指定がアプリと違う | 版・置き場所・プレースホルダーをそろえる |

手元で `root` を指定して作った出力は、Linux では所有者が `root` になります。削除できないときは所有者を確認してください。

## 7. 導入チェックリスト

- [ ] 使い捨ての DB にマイグレーションを当てて生成している
- [ ] 版と指定がアプリの設定とそろっている
- [ ] 表の数と対象のスキーマの漏れを検査している
- [ ] 主要な表と列に `COMMENT` がある
- [ ] 1 つのコマンドで実行でき、失敗しても DB を破棄する
- [ ] CI で生成し、生成物をコミットしない
- [ ] 公開の範囲を確認し、チームが読める場所に置いている

## 8. 参考

- [SchemaSpy](https://schemaspy.org/)
- [SchemaSpy のドキュメント](https://schemaspy.readthedocs.io/)
- [JIG導入ガイド](./JIG導入ガイド.md)
- [Living Documentation導入ガイド](./LivingDocumentation導入ガイド.md)
