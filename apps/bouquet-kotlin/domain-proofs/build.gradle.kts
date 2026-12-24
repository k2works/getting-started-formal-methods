// 証明（bmc4j）は、Kotest のテストと別のモジュールに置く。
// bmc4j はテストソース全体を走査するので、混ぜると、証明でないテストまで「証明」の対象になる（Bolt K0 の発見）。
plugins {
    kotlin("jvm")
    id("org.bmc4j")
}

kotlin { jvmToolchain(21) }

dependencies {
    testImplementation(project(":domain"))
}
