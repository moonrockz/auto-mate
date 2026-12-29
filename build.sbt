ThisBuild / organization := "io.github.moonrockz"
ThisBuild / scalaVersion := "3.9.0"
ThisBuild / version := "0.1.0-SNAPSHOT"

// Kyo RC7 pulls in JMH. Keep it off the classpath and out of dependency metadata.
lazy val excludeJmh = ExclusionRule(organization = "org.openjdk.jmh")
ThisBuild / excludeDependencies += excludeJmh
def kyo(module: String): ModuleID =
  ("io.getkyo" %% module % "1.0.0-RC7").excludeAll(excludeJmh)

lazy val root = project.in(file("."))
  .enablePlugins(LaikaPlugin)
  .settings(
    name := "mc-factory",
    publish / skip := true,
    Compile / mainClass := Some("moonrockz.factory.Main"),
    Compile / run / fork := true,
    Test / fork := true,
    Test / testFrameworks += new TestFramework("kyo.test.runner.SbtFramework"),
    scalacOptions ++= Seq(
      "-deprecation",
      "-unchecked",
      "-Wunused:all",
      "-Wconf:msg=@nowarn annotation does not suppress any warnings:s",
      "-Werror"
    ),
    libraryDependencies ++= Seq(
      kyo("kyo-core"),
      kyo("kyo-case-app"),
      kyo("kyo-test-runner") % Test
    ),
    Laika / sourceDirectories := Seq(baseDirectory.value / "docs"),
    Laika / target := baseDirectory.value / "target" / "docs",
    laikaExtensions ++= Seq(laika.format.Markdown.GitHubFlavor, laika.config.SyntaxHighlighting)
  )
