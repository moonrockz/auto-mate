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
    name := "auto-mate",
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
      "org.tomlj" % "tomlj" % "1.1.1",
      "org.scalameta" %% "scalameta" % "4.17.3",
      kyo("kyo-test-runner") % Test
    ),
    Laika / sourceDirectories := Seq(baseDirectory.value / "docs"),
    Laika / target := baseDirectory.value / "target" / "docs",
    laikaExtensions ++= Seq(laika.format.Markdown.GitHubFlavor, laika.config.SyntaxHighlighting)
  )

// The staged CLI runs directly from a consumer checkout, without starting sbt.
lazy val runtimeJars = taskKey[Seq[File]]("Collect auto-mate runtime libraries")
runtimeJars := Def.uncached {
  val converter = fileConverter.value
  val jars = (Runtime / externalDependencyClasspath).value.map(a => converter.toPath(a.data).toFile)
  require(jars.forall(_.isFile) && jars.map(_.getName).distinct.size == jars.size)
  jars
}
Compile / packageBin / packageOptions += Package.ManifestAttributes(
  "Class-Path" -> runtimeJars.value.map(f => "lib/" + f.getName).mkString(" ")
)
lazy val stage = taskKey[Unit]("Stage the CLI under target/auto-mate")
stage := Def.uncached {
  val output = baseDirectory.value / "target" / "auto-mate"
  val jar = fileConverter.value.toPath((Compile / packageBin).value).toFile
  IO.delete(output / "lib")
  IO.createDirectory(output / "lib")
  runtimeJars.value.foreach(f => IO.copyFile(f, output / "lib" / f.getName))
  IO.copyFile(jar, output / "auto-mate.jar")
  val launcher = output / "auto-mate"
  IO.copyFile(baseDirectory.value / "src" / "launcher" / "auto-mate", launcher)
  launcher.setExecutable(true)
  ()
}
