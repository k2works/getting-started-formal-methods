// 三言語比較編のベンチ（JMH）。既存の apps/bouquet は変更せず、別のビルドとして domain を取り込む。
// domain のコードも記事の記録も変わらない。Stainless の検証は、domain のコンパイルのたびに（キャッシュがなければ）走る。
val stainlessScalaVersion = "3.11.0-RC1-bin-20261213-84c455a-NIGHTLY"

ThisBuild / organization := "bouquet"
ThisBuild / version      := "0.1.0-SNAPSHOT"
ThisBuild / scalaVersion := stainlessScalaVersion

lazy val domain = ProjectRef(file("../bouquet"), "domain")

// domainTest と同じ LARA 版の Scala・オプションで、domain の TASTy を読む
lazy val benchmark = (project in file("."))
  .enablePlugins(JmhPlugin)
  .dependsOn(domain)
  .settings(
    name              := "bouquet-benchmark",
    scalaOrganization := "ch.epfl.lara",
    scalacOptions ++= List("-unchecked", "-deprecation", "-experimental"),
    libraryDependencies += "org.scalatest" %% "scalatest" % "3.2.19" % Test,
    excludeDependencies ++= Seq(
      ExclusionRule("org.scala-lang", "scala3-library_3"),
      ExclusionRule("org.scala-lang", "scala-library")
    ),
    publish / skip    := true
  )
