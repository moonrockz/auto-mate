package moonrockz.factory

import java.io.IOException
import java.nio.file.{Files, LinkOption, Path}
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** A filename is evidence of a possible build, never permission to run it. */
final case class BuildFile(name: String, tool: String)

object BuildFiles:
  val defaults: List[BuildFile] = List(
    BuildFile("automate.scala", "auto-mate"),
    BuildFile("factory.scala", "auto-mate"),
    BuildFile("build.sbt", "sbt"),
    BuildFile("build.zig", "Zig"),
    BuildFile("moon.mod", "MoonBit"),
    BuildFile("moon.mod.json", "MoonBit"),
    BuildFile("moon.work", "MoonBit"),
    BuildFile("package.json", "Node.js")
  )

  /** Only inspect direct entries. Preserve the caller's order across file systems. */
  def inspect(root: Path, candidates: List[BuildFile] = defaults): Either[String, List[BuildFile]] =
    try
      val names = Using.resource(Files.newDirectoryStream(root)) { entries =>
        val wanted = candidates.iterator.map(_.name).toSet
        entries
          .iterator()
          .asScala
          .filter(file => wanted(file.getFileName.toString))
          .filter(file => Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
          .map(_.getFileName.toString)
          .toSet
      }
      Right(candidates.filter(file => names(file.name)))
    catch
      case _: IOException | _: java.nio.file.DirectoryIteratorException =>
        Left(s"Cannot inspect '$root'. Check that it is a readable directory.")
