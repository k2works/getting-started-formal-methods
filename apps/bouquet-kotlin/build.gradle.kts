// 版は固定する（記事の数値と再現性のため）。bmc4j は 0.x なので、版を上げるときは記事の記録を取り直す。
plugins {
    kotlin("jvm") version "2.4.20" apply false
    id("org.bmc4j") version "0.7.0" apply false
}

subprojects {
    group = "bouquet"
    version = "0.1.0"

    repositories { mavenCentral() }

    // build.gradle.kts は、各モジュールの test タスクに「[モジュール名] Tests: succeeded N, failed M」を出させる。
    // 記事の検査（gulp article:verify-log）が、この行を読む。
    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        testLogging {
            events("passed", "failed", "skipped")
            showStandardStreams = false
        }
        // ロケールが C だと、日本語のテスト名が JBMC に渡るときに壊れ、証明が ENGINE_CRASH（unknown）になる（記事の「準備」に書く）
        environment("LC_ALL", "C.UTF-8")
        environment("LANG", "C.UTF-8")
        val moduleName = project.name
        afterSuite(KotlinClosure2<TestDescriptor, TestResult, Unit>({ desc, result ->
            if (desc.parent == null) {
                println("[$moduleName] Tests: succeeded ${result.successfulTestCount}, failed ${result.failedTestCount}")
            }
        }))
    }
}
