// 版は固定する（記事の数値と再現性のため）
plugins {
    kotlin("jvm") version "2.4.20"
    kotlin("plugin.allopen") version "2.4.20"
    id("org.jetbrains.kotlinx.benchmark") version "0.6.0"
}

group = "bouquet"
version = "0.1.0"

repositories { mavenCentral() }

kotlin { jvmToolchain(21) }

// JMH の @State クラスは open でなければならない
allOpen { annotation("org.openjdk.jmh.annotations.State") }

dependencies {
    implementation("bouquet:domain")
    implementation("org.jetbrains.kotlinx:kotlinx-benchmark-runtime:0.6.0")
    testImplementation("io.kotest:kotest-runner-junit5:6.2.5")
    testImplementation("io.kotest:kotest-assertions-core:6.2.5")
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "failed", "skipped")
        showStandardStreams = true
    }
    environment("LC_ALL", "C.UTF-8")
}

benchmark {
    targets { register("main") }
    configurations {
        named("main") {
            // 計測計画（comparison_scoring_formula.md）：fork 3、ウォームアップ 5 回 × 1 秒、計測 10 回 × 1 秒
            // `-Ponly=W2Benchmark` のように、測るベンチを絞れる
            (findProperty("only") as String?)?.let { include(it) }
            advanced("jvmForks", 3)
            warmups = 5
            iterations = 10
            iterationTime = 1
            iterationTimeUnit = "s"
            mode = "avgt"
            outputTimeUnit = "us"
            reportFormat = "json"
        }
    }
}
