---
type: Reference
title: "JIG導入ガイド"
description: "Java のコードから用語集・ドメインモデル・ユースケース・入出力の一覧を生成する JIG の導入手順（パッケージ構成、Javadoc の日本語名、サービスと入出力の認識条件、CI と公開、ずれを防ぐ検査、つまずきどころ）をまとめた導入ガイド。"
tags: [reference]
status: draft
generated: { by: claude-code/claude-sonnet-5-5, at: 2026-12-14T00:00:00Z }
---

# JIG 導入ガイド

## 1. 目的と対象

[JIG](https://github.com/dddjava/jig) は、Java のコンパイル結果とソースの Javadoc を解析して、設計ドキュメントを生成するツールです。図や一覧を手で描かずにコードから作るので、実装とのずれが起きにくくなります。

- **対象**: Java（Spring Boot）でドメイン駆動設計に取り組む開発チーム
- **前提**: JIG の実行には Java 21 以降が必要です
- **確認した版**: JIG 2026.9.1（本書の認識条件は、この版で確認したものです）

生成されるドキュメントは次のとおりです。入口は `index.html` です。

| ファイル | 名前 | 主に分かること |
| :--- | :--- | :--- |
| `glossary.html` | 用語集 | パッケージ・クラス・メソッド・フィールドの日本語名と説明 |
| `package.html` | パッケージ関連 | パッケージ間の依存の向き |
| `domain.html` | ドメインモデル | ドメイン層の型と関係 |
| `usecase.html` | ユースケース | サービスのメソッドと呼び出し先 |
| `inbound.html` | 入力インタフェース | HTTP のエンドポイントや定期処理の入口 |
| `outbound.html` | 出力インタフェース | 出力ポート、アダプター、表の CRUD |
| `insight.html` | インサイト | 複雑度や規模などの指標 |
| `list-output.html` | 一覧出力 | 業務ルール（型・列挙）とアプリケーションの一覧 |
| `library-dependency.html` | ライブラリ依存情報 | 外部ライブラリとの依存 |

## 2. 導入の全体像

```plantuml
@startuml
start
:Gradle プラグインを入れる;
:ドメインのパッケージ名をそろえる;
:Javadoc に日本語名を書く;
:サービス・入力・出力を JIG が認識できるようにする;
:jigReports を実行して警告を確かめる;
:CI で生成し、ドキュメントサイトに公開する;
:ずれを検査するテストを足す;
stop
@enduml
```

最初の 2 つだけでもドキュメントは生成できます。3 番目以降で読める内容になります。一度に全部をそろえず、1 つのモジュールで試してから広げてください。

## 3. 導入ステップ

### 3.1 Gradle プラグインを追加する

```groovy
plugins {
    id 'java'
    id 'org.dddjava.jig-gradle-plugin' version '2026.9.1'
}
```

```bash
./gradlew jigReports
```

出力先は `build/jig/` です。まずは設定を書かず、既定値で実行します。

出力する種類やパッケージの範囲を変えるときは、`jig {}` ブロックか `jig.properties` を使います。

### 3.2 ドメインのパッケージ名をそろえる

JIG がドメインの型と見なすのは、完全修飾名が次の正規表現に一致するものです（`jig.pattern.domain` で変更できます）。

```text
.+\.domain\.(model|type)\..+
```

次のような構成なら、設定なしで認識されます。

```text
com.example.<コンテキスト>.domain.model.aggregates
com.example.<コンテキスト>.domain.model.entities
com.example.<コンテキスト>.domain.model.valueobjects
```

`domain.events` のように `domain.model` の外に置いた型は、ドメインモデルに出ません。含めたい場合は、パターンを広げるかパッケージを移すかを設計の判断として決めます。

### 3.3 Javadoc に日本語名を書く

JIG は Javadoc の **最初の改行か最初の「。」の早い方まで** を日本語名にし、残りを説明にします。

```java
/**
 * 注文。顧客が確定した購入の単位。
 */
public class Order {
}
```

パッケージの日本語名は `package-info.java` の Javadoc から読みます。

```java
/**
 * 集約。一貫性を保つ単位と、そのリポジトリ。
 */
package com.example.ordering.domain.model.aggregates;
```

- 1 行目は名前だけにし、ユビキタス言語の用語とそろえます
- 層や分類の呼び名（ドメイン層、集約、値オブジェクトなど）は、すべてのパッケージで統一します

### 3.4 サービスを認識させる

JIG は、`@Service`（Spring か `org.dddjava.jig.annotation.Service`）が付いた型をサービス（ユースケース）と見なします。クラス名では判定しません。

Bean を設定クラスの `@Bean` で組み立てる方針の場合は、次のどちらかを選びます。

- `org.dddjava.jig.annotation.Service` を使います。Spring の部品探索に影響しませんが、JIG のライブラリへの依存が増えます
- Spring の `@Service` を **JIG が読むための印** として付け、部品探索からそのパッケージを除外します

後者の場合、同じ名前の Bean は `@Bean` の定義が黙って上書きするので、二重登録は起動では見つかりません。除外の設定はテストで固定してください。

```java
@SpringBootApplication
@ComponentScan(excludeFilters = {
    @ComponentScan.Filter(type = FilterType.CUSTOM, classes = TypeExcludeFilter.class),
    @ComponentScan.Filter(type = FilterType.CUSTOM, classes = AutoConfigurationExcludeFilter.class),
    @ComponentScan.Filter(type = FilterType.REGEX, pattern = "com\\.example\\..+\\.application\\..+")
})
public class Application {
}
```

`@ComponentScan` を自分で書くと、`@SpringBootApplication` が持つ除外フィルターが置き換わります。上の例のように 2 つのフィルターも書いてください。

### 3.5 入力インタフェースを認識させる

JIG が入口と見なすのは次の 3 種類です。

| 種類 | 条件 |
| :--- | :--- |
| HTTP API | `@Controller`・`@RestController`・`@ControllerAdvice` のクラスにある `@RequestMapping` 系のメソッド |
| 定期処理 | `@Scheduled` のメソッド |
| キュー | `@RabbitListener` のメソッド |

`@EventListener` などのアプリケーションイベントのリスナーは入口に出ません。ハンドラーに `@Service` を付ければ、ユースケースとしては確認できます。

### 3.6 出力インタフェースと CRUD を認識させる

- 出力アダプターは `@Repository` の付いた型です。実装しているインタフェースが出力ポートになります
- MyBatis の表の CRUD は、`@Mapper` の付いたインタフェースと、その XML の SQL から読みます

**注意: MyBatis で独自の型ハンドラーを使うと CRUD が欠落することがあります。** JIG は素の MyBatis の設定で XML を読むため、アプリの設定（`mybatis.type-handlers-package` など）で登録した型ハンドラーを知りません。`UUID` のように MyBatis に標準の型ハンドラーがない型を使うと、次のエラーが出ます。ビルドは成功するので、気づきにくい状態です。

```text
IllegalStateException: No typehandler found for property id
```

回避策は、XML の該当する引数に型ハンドラーを明示することです。

```xml
<idArg column="id" name="id" javaType="java.util.UUID"
       typeHandler="com.example.platform.mybatis.UuidTypeHandler"/>
```

### 3.7 CI で生成する

CI で `jigReports` を実行し、`build/jig/` を成果物として保存します。生成物はコミットしません。GitHub Actions の例です。

```yaml
- name: JIG の設計ドキュメントを生成する
  run: ./gradlew jigReports

- name: 設計ドキュメントを保存する
  uses: actions/upload-artifact@v4
  with:
    name: jig
    path: build/jig/
```

### 3.8 ドキュメントサイトに公開する

チームがいつでも読めるように、CI で生成してドキュメントサイトに載せます。

1. サイトのビルドの前に `jigReports` を実行します
2. `build/jig/` をサイトの静的ファイルの置き場所に写します
3. サイトのナビゲーションから `index.html` にリンクします
4. 写し先を `.gitignore` に追加します

サイトのビルドのジョブにも Java のセットアップが必要です。

## 4. コードと文書のずれを防ぐ

JIG は生成するだけで、正しさは判定しません。判定はテストで行います。

| 検査 | 確かめること |
| :--- | :--- |
| 用語の整合 | 集約・エンティティ・値オブジェクトが用語集にあり、Javadoc の 1 行目が日本語名と一致する |
| 層の依存（ArchUnit など） | 依存の向き、サービスの `@Service` の付け忘れ |
| 部品探索の除外 | 除外したパッケージが Spring の部品探索に拾われない |

ほかの生成ツールとは、次のように分担します。

| ツール | 対象 |
| :--- | :--- |
| JIG | 型・用語・ユースケース・入出力 |
| Spring Modulith の Documenter | モジュールの図と説明 |
| SchemaSpy | ER 図 |

## 5. 使いどころ

- **定期的な見直し**: JIG の用語集と、設計時の用語集を見比べる
- **設計レビュー**: `package.html` で依存の向きを、`domain.html` で集約の関係を確かめる
- **機能追加の後**: `usecase.html` と `inbound.html` に新しいサービスと入口が出ているか確かめる
- **用語の確認**: `glossary.html` で、日本語名のない型や、名前が説明文になっている型を探す

## 6. つまずきどころ

| 症状 | 原因 | 対処 |
| :--- | :--- | :--- |
| ドメインモデルが空、または型が足りない | パッケージが `.domain.model.` / `.domain.type.` に一致しない | パッケージをそろえるか `jig.pattern.domain` を指定する |
| ユースケースが出ない | `@Service` がない | 3.4 節の方法で付ける |
| 日本語名が長い文になる | 1 行目が「。」のない説明文 | 1 行目を名前だけにして「。」で区切る |
| イベントのリスナーが入力に出ない | 検出の対象外の注釈 | ユースケース側で確認する |
| 「SQL 読み込み一部失敗」の警告 | 解析に失敗したマッパーがある | ログの `Error parsing Mapper XML` で対象を特定する（3.6 節） |
| 出力が古い | 前回の生成物が残っている | `./gradlew jigReports --rerun-tasks` |

`BUILD SUCCESSFUL` でも解析の失敗は起きます。導入時はログと出力の警告を必ず確認してください。

## 7. 導入チェックリスト

- [ ] プラグインを追加し、`jigReports` が成功する
- [ ] ログに `Error parsing Mapper XML` などの解析の失敗がない
- [ ] ドメインのパッケージがすべて `domain.html` に出る
- [ ] 主要な型と `package-info.java` に日本語名がある
- [ ] サービスが `usecase.html` に出る
- [ ] 用語集とコードの整合を検査するテストがある
- [ ] CI で生成し、生成物をコミットしない
- [ ] チームが読める場所に公開している

## 8. 参考

- [JIG（dddjava/jig）](https://github.com/dddjava/jig)
- [JIG Gradle プラグイン](https://github.com/dddjava/jig/tree/main/jig-gradle-plugin)
- [Living Documentation導入ガイド](./LivingDocumentation導入ガイド.md)
- [アノテーション導入ガイド](./アノテーション導入ガイド.md)
