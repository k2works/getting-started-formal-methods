# bouquet-souther

連載「花束問題で学ぶ形式手法プログラミング（Souther 編）」のモデルです。業務ルールを [Souther](https://github.com/souther-lang/souther) で書いています。ビルド記述はありません。`souther examples` と `souther fmt` が、単一のファイルまたはファイル群に対して動きます。

| 道具 | 版 |
| :-- | :-- |
| Souther | 0.5.1（GitHub Release の `souther`。`SHA256SUMS` と照合する） |
| JDK | 25（Temurin 25+36 で確認） |

```bash
# 例の実行と十分性の測定（`!` が残ると --strict は失敗する）
souther examples $(find src -name '*.sou' | sort) --strict

# 書式（`-w` で書き換え）
souther fmt --check $(find src -name '*.sou' | sort)
```

起動スクリプトが最初に作るクラス・データの保存（`~/.cache/souther/<版>.jsa`）は、`souther --version` のようにコンパイルへ届かないコマンドが先に作ると、後の `souther examples` が `IncompatibleLibraryError` で止まることがあります。そのときは `~/.cache/souther` を消して `souther examples` からやり直します。

モデルは `src/main/souther/bouquet/` にあります。記事（`docs/article/bouquet-formal-methods-souther/`）は、`// article:begin <名前>` と `// article:end <名前>` で囲んだ範囲を差し込みます。
