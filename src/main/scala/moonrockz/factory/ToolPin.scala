package moonrockz.factory

import org.tomlj.TomlTable
import scala.jdk.CollectionConverters.*

/** A literal mise tool request. Keep backend options separate from the version. */
final case class ToolPin private (name: String, version: String, versionPrefix: Option[String]):
  def argument: String =
    val options = versionPrefix.fold("")(prefix => s"[version_prefix=$prefix]")
    s"$name$options@$version"

object ToolPin:
  private val tool =
    """[A-Za-z][A-Za-z0-9_-]*|npm:[A-Za-z0-9_-]+|github:[A-Za-z0-9_-]+/[A-Za-z0-9_-]+""".r
  private val release = """(?:[A-Za-z]+-)?[0-9]+(?:\.[0-9]+)*""".r
  private val prefix = """[A-Za-z0-9_-]+""".r

  /** Reject the entire set when a request needs unsupported mise semantics. */
  private[factory] def parse(value: Any): Option[List[ToolPin]] = value match
    case null             => Some(Nil)
    case table: TomlTable =>
      val names = table.keySet().asScala.toList
      val pins = names.filter(tool.matches).flatMap { name =>
        table.get(java.util.List.of(name)) match
          case v: String if release.matches(v) => Some(ToolPin(name, v, None))
          case options: TomlTable
              if name.startsWith("github:") &&
                options.keySet().asScala.toSet == Set("version", "version_prefix") =>
            (options.get("version"), options.get("version_prefix")) match
              case (v: String, p: String) if release.matches(v) && prefix.matches(p) =>
                Some(ToolPin(name, v, Some(p)))
              case _ => None
          case _ => None
      }
      Option.when(pins.size == names.size)(pins)
    case _ => None
