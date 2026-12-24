# 付録 A 環境構築の落とし穴

この付録は、Souther 版を作る間に、筆者の環境（クラウドのコンテナ）で起きたことの記録です。

- **再現した**：この連載のコマンドで、出力を保存してあるもの
- **筆者の環境で起きた**：作業の記録に残っているが、この付録のために再現していないもの

## 落とし穴 1 JDK 25 が要る（筆者の環境で起きた）

Souther 0.5.1 は、JDK 25 で動きます。筆者の環境では、JDK の配布 API（`api.adoptium.net`）に届かなかったので、GitHub Release（`adoptium/temurin25-binaries`）の URL から、直接取りました。CI は `actions/setup-java` の `temurin` / `25` を使います。

## 落とし穴 2 `souther` は、GitHub Release の直 URL で取る（筆者の環境で起きた）

`souther` は、単一の実行ファイルです。筆者の環境では、GitHub の API には届かず、Release の直 URL（`https://github.com/souther-lang/souther/releases/download/v0.5.1/souther`）には届きました。CI では、取得したファイルの SHA-256 を、Release の `SHA256SUMS` の値と照合します。

## 落とし穴 3 最初のコマンドは `examples` にする（筆者の環境で起きた）

起動スクリプトは、最初の実行で、クラス・データの保存（`~/.cache/souther/<版>.jsa`）を作ります。`souther --version` のように、コンパイルに届かないコマンドが先に作ると、後の `souther examples` が `IncompatibleLibraryError` で止まることがありました。`~/.cache/souther` を消して、`examples` からやり直すと、直りました。

## 落とし穴 4 `--strict` を付けないと、`!` が残っても通る（再現した）

`souther examples` は、`!`（境界の行の抜け）が残っていても、終了コード 0 で終わります。ビルドで止めたいときは、`--strict` を付けます。第 5 章の「変異を入れる」に、保存した出力があります。

## 落とし穴 5 Maven は要らなかった（再現した）

筆者の環境では、Maven Central が 429（アクセス過多）を返しました。しかし、この連載は、Maven を使いません。`souther compile` が `.class` を作り、**実行時ライブラリは、`souther` の実行ファイルに含まれる**ので、`javac` と `java` のクラスパスに、その実行ファイルを置くだけです（`apps/bouquet-souther/run-java.sh`、第 6 章）。`souther backend`（別の実装先を Maven Central から取る）は、試していません。

## 落とし穴 6 標準エラーに、ノイズが出ることがある（筆者の環境で起きた）

筆者の環境には、`JAVA_TOOL_OPTIONS` が設定されていて、`Picked up JAVA_TOOL_OPTIONS: ...` の行が、標準エラーに出ました。保存した出力は、この行を取り除いてあります。CI には、この行は出ません。

## 落とし穴 7 `souther fmt -w` は、例の行を組み直す（筆者の環境で起きた）

`souther fmt -w` は、長い例の行を、複数行に直します。`// article:begin` と `// article:end` の印は、そのまま残ります。ただし、**例の文字列を前提にした置換**は、書式を直したあとに、行がずれることがあります。例を機械的に書き換えるときは、`fmt` を先にかけてください。
