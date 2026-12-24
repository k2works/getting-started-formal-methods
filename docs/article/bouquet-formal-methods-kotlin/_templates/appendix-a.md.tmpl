# 付録 A 環境構築の落とし穴

この付録は、Kotlin 版を作る間に、筆者の環境で起きたことの記録です。

- **再現した**：この付録のために、もう一度起こして出力を保存したもの
- **筆者の環境で起きた**：作業の記録に残っているが、この付録のために再現していないもの

## 落とし穴 1 Maven Central が 429 を返す（筆者の環境で起きた）

筆者のクラウド環境では、`repo1.maven.org` と `repo.maven.apache.org` が 429（アクセス過多）を返し、Gradle の依存の取得が止まりました。`~/.gradle/init.d/mirror.init.gradle` に、別のミラー（`https://maven-central.storage-download.googleapis.com/maven2/`）を書くと、取得できました。

```groovy
def mirror = 'https://maven-central.storage-download.googleapis.com/maven2/'
settingsEvaluated { settings ->
    settings.pluginManagement.repositories {
        clear()
        maven { url mirror }
        gradlePluginPortal()
    }
}
allprojects {
    buildscript.repositories { maven { url mirror } }
    repositories {
        all { if (it instanceof MavenArtifactRepository && it.url.toString().contains('repo.maven.apache.org')) { remove it } }
        maven { url mirror }
    }
}
```

429 は、ネットワークと時間帯に左右されます。起きなければ、不要です。

## 落とし穴 2 bmc4j は `LC_ALL=C.UTF-8` が要る（筆者の環境で起きた）

証明の名前に日本語を使うと、ロケールが `C` のとき、JBMC が `ENGINE_CRASH` で落ちました。`LC_ALL=C.UTF-8` を付けて実行します。`build.gradle.kts` の `Test` タスクの環境変数に書いてあります。

## 落とし穴 3 bmc4j は、テストソース全体を走査する（筆者の環境で起きた）

bmc4j は、テストのソースセット全体から `@BmcProof` を探します。Kotest のテストと同じ場所に置くと、走査と実行が重くなります。**証明は別モジュール（`domain-proofs`）に置きます**。

## 落とし穴 4 Lincheck は、JVM の内部に入る（筆者の環境で起きた）

JDK 21 で Lincheck を動かすと、`--add-opens java.base/jdk.internal.misc=ALL-UNNAMED` などの起動オプションが要ります。`concurrency`・`application` の `build.gradle.kts` に書いてあります。

## 落とし穴 5 Lincheck の既定のシナリオは、競合を作れないことがある（再現した）

第 8 章のとおり、既定では、並行する部分の前後に、逐次の操作が足されます。1 つしかない在庫が、先に使われると、競合は起きません。`actorsBefore(0)`・`actorsAfter(0)` で外します。実測のメモは、`results/kd_probe.txt` にあります。

## 落とし穴 6 TLC・SPIN は、この環境にない（筆者の環境で起きた）

Kotlin 版を作った環境には、TLC と SPIN が入っていませんでした。第 6〜8 章と第 10 章は、Scala 版の保存結果を引用し、そう書いています。再実行するには、Scala 版の `apps/bouquet/verification/run-tla.sh`・`run-spin.sh` を使います。

## 落とし穴 7 証明が refuted なら、ビルドは赤になる。ただしコンパイルは止まらない（再現した）

`:domain-proofs:test` は、証明が refuted だと失敗し、ビルドも赤になります（`shipDate` を壊して確かめました）。止まるのはテストの実行で、コンパイルは止まりません。壊して試すときは、`domain-test` が先に落ちて証明が実行されないことがあるので、`--continue` を付けます。件数は、ログの `bmc4j: N proofs -> …` の行で確かめます。`article:verify-log` が、この行とテストの件数を、記録ファイルと突き合わせます。
