package moonrockz.factory

import java.nio.file.{Files, Path}
import kyo.test.*
import scala.jdk.CollectionConverters.*
import scala.util.Using

class BuildFilesTest extends Test[Any]:
  private def inProject[A](test: Path => A): A =
    val root = Files.createTempDirectory("mc-factory-")
    try test(root)
    finally
      Using.resource(Files.walk(root)) { paths =>
        paths.iterator().asScala.toList.reverse.foreach(Files.delete)
      }

  "reports mixed builds in a stable order without parsing their contents" in {
    inProject { root =>
      Files.writeString(root.resolve("package.json"), "invalid JSON")
      Files.createFile(root.resolve("build.sbt"))
      Files.createFile(root.resolve("moon.work"))
      val expected = List(
        BuildFile("build.sbt", "sbt"),
        BuildFile("moon.work", "MoonBit"),
        BuildFile("package.json", "Node.js")
      )
      assert(BuildFiles.inspect(root) == Right(expected))
    }
  }

  "ignores directories, nested builds and unrelated files" in {
    inProject { root =>
      val nested = Files.createDirectory(root.resolve("build.sbt"))
      Files.createFile(nested.resolve("build.zig"))
      Files.createFile(root.resolve("README.md"))
      assert(BuildFiles.inspect(root) == Right(Nil))
    }
  }

  "allows another project to supply its own build markers" in {
    inProject { root =>
      Files.createFile(root.resolve("Makefile"))
      val markers = List(BuildFile("Makefile", "Make"))
      assert(BuildFiles.inspect(root, markers) == Right(markers))
    }
  }

  "distinguishes a missing directory from an empty one" in {
    inProject { root =>
      assert(BuildFiles.inspect(root.resolve("missing")).isLeft)
    }
  }
