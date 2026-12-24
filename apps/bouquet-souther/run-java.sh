#!/bin/sh
# Souther のモデルをコンパイルし、Java から呼ぶ小さなプログラムを動かす。
# `souther` の実行ファイルは、実行時ライブラリを含む jar でもあるので、そのままクラスパスに置く。
set -eu
cd "$(dirname "$0")"
SOUTHER="$(command -v souther)"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
souther compile $(find src/main/souther -name '*.sou' | sort) -d "$OUT/classes" > /dev/null
javac -cp "$OUT/classes:$SOUTHER" -d "$OUT/app" src/main/java/app/Main.java
java -cp "$OUT/app:$OUT/classes:$SOUTHER" app.Main
