plugins { kotlin("jvm") }

kotlin { jvmToolchain(21) }

// 並行の検査（Lincheck）は、証明（domain-proofs）や Kotest（domain-test）と実行時間・走査が違うので、別のモジュールに置く。
dependencies {
    implementation(project(":domain"))
    testImplementation("io.kotest:kotest-runner-junit5:6.2.5")
    testImplementation("io.kotest:kotest-assertions-core:6.2.5")
    testImplementation("org.jetbrains.kotlinx:lincheck:2.39")
}

tasks.withType<Test>().configureEach {
    // Lincheck は JVM の内部（java.base）へ入る
    jvmArgs(
        "--add-opens", "java.base/jdk.internal.misc=ALL-UNNAMED",
        "--add-exports", "java.base/jdk.internal.util=ALL-UNNAMED",
        "--add-exports", "java.base/sun.security.action=ALL-UNNAMED",
    )
}
