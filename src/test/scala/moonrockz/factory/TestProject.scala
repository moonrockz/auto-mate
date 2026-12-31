package moonrockz.factory

import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*
import scala.util.Using

private[factory] object TestProject:
  def inProject[A](test: Path => A): A =
    val root = Files.createTempDirectory("auto-mate-")
    try test(root)
    finally
      Using.resource(Files.walk(root)) { paths =>
        paths.iterator().asScala.toList.reverse.foreach(Files.delete)
      }
