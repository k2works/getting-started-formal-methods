# 付録 A 環境構築の落とし穴

この付録は、この連載を作る間に筆者の環境で起きたことの記録です。次の 2 種類に分けて書きます。

- **再現した**：この付録のために、もう一度起こして出力を保存したもの
- **筆者の環境で起きた**：プロジェクトの記録に残っているが、この付録のために再現していないもの。環境によっては、起きません

## 落とし穴 1 Scala と Stainless のバージョンが 1 つに決まる（筆者の環境で起きた）

Stainless 0.11.5 が受け付ける Scala は、LARA 版の 3.11.0-RC1 nightly だけでした。一般に配られている Scala 3.6.4 などでは、動きません。そのため、`domain` はこの版で、sbt は 1.13.2 で動かします。決定の理由は ADR 0001（[Scala と Stainless のバージョン](../../adr/bouquet/0001-scala-and-stainless-versions.md)）にあります。

テストは、Stainless の対象外の別モジュール（`domainTest`）に置き、`-experimental` を付けて実行します。

## 落とし穴 2 Maven Central が 429 を返す（筆者の環境で起きた）

筆者のクラウド環境では、`repo1.maven.org` が 429（アクセス過多）を返し、sbt の依存の取得が止まりました。次の 2 つで取得できました。

- `~/.sbt/repositories` に、別のミラー（`https://maven-central.storage-download.googleapis.com/maven2/`）を書く
- sbt に `-Dsbt.override.build.repos=true` を付けて、この設定を優先させる

```bash
SBT_OPTS=-Dsbt.override.build.repos=true sbt "domainTest/test"
```

429 は、ネットワークと時間帯に左右されます。起きなければ、不要です。

## 落とし穴 3 日本語が `???` になる（再現した）

TLC の出力に出る日本語の値が、`???` になることがありました。ロケールが `C` のとき、Java の標準出力の文字コードが ASCII になるためです。

```text
$ LANG=C LC_ALL=C java -cp tla2tools.jar tlc2.TLC -deadlock -config Resend_Loose.cfg BouquetResend | grep "st ="
/\ st = (o1 :> "???" @@ o2 :> "???")

$ LANG=C.UTF-8 LC_ALL=C.UTF-8 java -Dstdout.encoding=UTF-8 -cp tla2tools.jar ... | grep "st ="
/\ st = (o1 :> "受注済" @@ o2 :> "受注済")
```

対処は、`LANG=C.UTF-8 LC_ALL=C.UTF-8` を指定し、Java に `-Dstdout.encoding=UTF-8` を渡すことです。この連載の保存した出力は、この指定で取りました。`run-tla.sh` は OK/NG の要約だけを出し、`-Dfile.encoding=UTF-8` を指定しているだけです。反例の道筋を自分で見るときは、上の指定を付けて、TLC を直接実行してください（第 6 章）。

sbt のテスト名の日本語が `???` になるときも、同じ指定（`LC_ALL=C.UTF-8`）で直ります（第 1 章の準備）。

## 落とし穴 4 `gulp` に `--log` を渡すと Node のオプションとして扱われる（再現した）

`article:record` にログの場所を渡すとき、最初は `--log=<file>` と書きました。

```text
$ npx gulp article:record --log=/tmp/ci9.log
Error: illegal value for flag --log=/tmp/ci9.log of type bool
To set or unset a boolean flag, use --flag or --no-flag.
Try --help for options
```

`--log` は gulp や Node 側の名前と衝突します。そこで、このタスクのオプション名を `--sbt-log=<file>` にしました。

## 落とし穴 5 `node --test` にディレクトリを渡すと動かない（再現した）

検査ツールのテストを、ディレクトリを指定して実行すると、モジュールが見つからないエラーになりました（Node 22.23）。

```text
$ node --test ops/scripts/article
# node:internal/modules/cjs/loader:1433
#   throw err;
#   ^
# Error: Cannot find module '<repo>/ops/scripts/article'
```

ファイル名のパターンで渡すと、動きます。

```text
$ node --test ops/scripts/article/*.test.js
# tests 29
# pass 29
# fail 0
```

## 落とし穴 6 2 コアの CI で、テストが止まる（筆者の環境で起きた）

Bolt 7 で、手元では通る並行のテストが、CI（2 コア）で 20 分止まりました。プロジェクトの記録（`aidlc/spaces/default/knowledge/documents/bouquet/学びとガードレール.md`）には、原因が次のように書かれています。

- fs2 の `take(2)` は、購読を始める前に追記が済んでしまうと、終わらない

手元で近い条件を作るには、使うコアを 2 つに絞ります。

```bash
taskset -c 0,1 sbt compile test
```

この付録のためには、再現していません。対処は、次の 2 つです（同じ記録より）。

- 並行・購読のテストは、**最初の出力を待ってから**動かす
- テストに timeout を付ける

## 起きたら、この順で疑う

| 症状 | まず疑うこと |
| :-- | :-- |
| 依存の取得が止まる・429 | 落とし穴 2。ミラーと `-Dsbt.override.build.repos=true` |
| Stainless が Scala を受け付けない | 落とし穴 1。LARA 版の Scala と、sbt のバージョン |
| TLC の出力が `???` | 落とし穴 3。ロケールと `-Dstdout.encoding=UTF-8` |
| `gulp` が不明なオプションで落ちる | 落とし穴 4。`--sbt-log=` |
| CI だけテストが終わらない | 落とし穴 6。コアを絞って再現し、購読の待ち合わせを疑う |
