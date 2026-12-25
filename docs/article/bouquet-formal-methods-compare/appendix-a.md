# 付録 A 再現手順

この連載の数字は、次の手順で再現できます。**計測は、同時に他の重い処理を走らせずに、1 つずつ実行してください**（4 コアの環境で、並行する処理は結果を乱します）。

## 1. 共通の入力と期待ハッシュ

```text
node ops/scripts/benchmark/generate.js
```

固定シードの乱数で、W1・W2・W4 の入力（`apps/benchmark-data/*.json`）を作り、出力の期待ハッシュ（`expected*.json`）を JavaScript の参照実装から作ります。入力ファイルは大きいので、リポジトリには入れていません（`.gitignore`）。

## 2. 出力ハッシュの一致（計測の前提）

```text
# Rust
cd apps/benchmark-rust && cargo test -- --nocapture
# Kotlin
cd apps/benchmark-kotlin && LC_ALL=C.UTF-8 ./gradlew --no-daemon test -i
# Scala
cd apps/benchmark-scala && LC_ALL=C.UTF-8 sbt -batch test
```

テストは、期待ハッシュと一致したあとに `[W1 hash match] <言語> n=<規模>`（W2・W4・W5 も同じ形）の行を出します。三言語の出力をつないだログを、`gulp article:record --series=compare --compare-log=<ログ>` に渡すと、記録 `results/bouquet-compare.json` ができます。

## 3. 計測

```text
# Rust（Criterion）
cd apps/benchmark-rust && cargo bench --bench w1

# Kotlin（JMH、fork 3・ウォームアップ 5 回・計測 10 回）
cd apps/benchmark-kotlin && LC_ALL=C.UTF-8 ./gradlew --no-daemon benchmark [-Ponly=W2Benchmark]

# Scala（JMH）。スタックを広げる（-Xss512m）。W1・W4 の重い規模は -p で絞る
cd apps/benchmark-scala && LC_ALL=C.UTF-8 sbt -batch "Jmh/run W2Benchmark -f 3 -wi 5 -i 10 -w 1 -r 1 -bm avgt -tu us -jvmArgs -Xss512m -rf json -rff /tmp/w2.json"
```

生の出力は、`results/raw/` に保存しています。

## 4. メモリと起動

`/usr/bin/time` がない環境のため、子プロセスの最大 RSS と壁時計を測る小さなスクリプトを使いました。

```python
# 子プロセスの最大 RSS と壁時計を測る。使い方: python3 peak.py <コマンド> [引数...]（/usr/bin/time が無い環境用）
import resource, subprocess, sys, time
t=time.time(); p=subprocess.run(sys.argv[1:],capture_output=True,text=True); e=time.time()-t
print(f"{e:.3f} s  {resource.getrusage(resource.RUSAGE_CHILDREN).ru_maxrss} KB  rc={p.returncode} {p.stdout.strip()[:16]}")
```

対象は、W2 を 1 回だけ実行して終わる `Cold`（Rust は `examples/cold.rs`、Kotlin・Scala は `Cold.kt`・`Cold.scala`）です。Rust は `--release` でビルドしたもの、JVM は `java -cp <クラスパス> bouquet.benchmark.Cold <件数>`（Scala は `-Xss512m`）を、`python3 peak.py` に渡します。

## 5. 表・採点・チャートの再生成

```text
node ops/scripts/benchmark/guarantees.js   # 第 1 章の表
node ops/scripts/benchmark/scores.js       # 第 5〜7 章の表とレーダーチャート
npx gulp article:build --series=compare    # 章を作り直す
npx gulp article:check --series=compare    # 記事と実コードの同期の検査
node --test ops/scripts/article/*.test.js ops/scripts/benchmark/*.test.js
```

作り直し忘れは、テストと `article:check` が見つけます。

## 6. 環境の落とし穴

- sbt が入っていない環境では、GitHub の配布物から取得します。Maven Central が 429 を返す環境では、ミラーを設定し、`-Dsbt.override.build.repos=true` を付けます（Scala 編・Kotlin 編の付録 A）
- Scala のベンチは、Scala 編の付録 A の手順で、Stainless（`npx gulp stainless:setup`）を用意してから実行します
- Kotlin の JMH の JSON は、`build/reports/benchmarks/main/<日時>/main.json` に出ます。複数あるときは、最新のものを選びます
- Rust の Criterion は、`cargo bench -- --warm-up-time` のように、ライブラリ側のハーネスにオプションを渡せません。ベンチを `benches/` に置き、`--bench w1` で選びます
