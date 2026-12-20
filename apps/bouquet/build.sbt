// Stainless 0.11.5 は LARA 版の Scala 3 nightly だけを受け付ける（ADR 0001）。
// Stainless を有効にしないモジュールは grokkingfp-excersice の規約どおり 3.6.4 を使う。
val stainlessScalaVersion = "3.11.0-RC1-bin-20261213-84c455a-NIGHTLY"
val guideScalaVersion     = "3.6.4"

ThisBuild / organization := "bouquet"
ThisBuild / version      := "0.1.0-SNAPSHOT"
ThisBuild / scalaVersion := guideScalaVersion
ThisBuild / scalacOptions ++= List("-unchecked", "-deprecation", "-explain")

val testDependencies = Seq(
  "org.scalatest"     %% "scalatest"       % "3.2.19"   % Test,
  "org.scalatestplus" %% "scalacheck-1-16" % "3.2.14.0" % Test
)

lazy val root = (project in file("."))
  .aggregate(domain, domainTest)
  .settings(name := "bouquet")

// 検証対象の純粋なドメイン層
lazy val domain = (project in file("domain"))
  .enablePlugins(StainlessPlugin)
  .settings(
    name         := "bouquet-domain",
    scalaVersion := stainlessScalaVersion
  )

// domain のテスト。Stainless のプラグインはテストのコード（ScalaTest・java.time）も抽出しようとして失敗するため、
// プラグインを有効にしない別モジュールに置く。domain と同じ LARA 版の Scala でコンパイルする（TASTy を読むため）。
lazy val domainTest = (project in file("domain-test"))
  .dependsOn(domain)
  .settings(
    name              := "bouquet-domain-test",
    scalaVersion      := stainlessScalaVersion,
    scalaOrganization := "ch.epfl.lara",
    // Stainless でコンパイルした定義には @experimental（qualifiedTypes）が付くため、使う側も experimental にする
    scalacOptions += "-experimental",
    libraryDependencies ++= testDependencies,
    excludeDependencies ++= Seq(
      ExclusionRule("org.scala-lang", "scala3-library_3"),
      ExclusionRule("org.scala-lang", "scala-library")
    ),
    publish / skip    := true
  )
