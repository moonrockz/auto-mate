package moonrockz.factory

import java.io.IOException
import java.nio.file.{Files, LinkOption, Path}
import org.tomlj.{Toml, TomlArray, TomlTable}
import scala.jdk.CollectionConverters.*

/** Static declarations from a single project file. Never ask mise to evaluate the project here. */
final case class MiseTasks(source: String, tasks: Map[String, Task]):
  def listing: String =
    val rows = tasks.values.toList.sortBy(_.name).map { task =>
      task.action match
        case Action.Unsupported(reason) => s"${task.name}  (preview only: $reason)"
        case _                          => task.name
    }
    (s"$source (${rows.size} tasks)" :: rows).mkString("\n")

object MiseTasks:
  private val sources = List(".config/mise/config.toml", "mise.toml", ".mise.toml")
  private[factory] val namePattern = "[a-zA-Z0-9_][a-zA-Z0-9_.:-]*".r
  private val supported = Set("run", "description", "depends", "wait_for")

  def read(root: Path): Either[String, MiseTasks] =
    try
      sources.filter(p => Files.exists(root.resolve(p), LinkOption.NOFOLLOW_LINKS)) match
        case Nil => Left(s"No mise task file in '$root'. Looked for ${sources.mkString(", ")}.")
        case List(file) =>
          val path = root.resolve(file)
          if !regular(root, path) then
            Left(s"Expected a regular project file without symbolic links at $file.")
          else
            val overrides =
              List(".config/mise/config.local.toml", "mise.local.toml", ".mise.local.toml")
            if overrides.exists(local => conflicts(root, root.resolve(local))) then
              Left("Cannot resolve local mise task overrides. Use mise run.")
            else parse(file, Files.readString(path))
        case files =>
          Left(s"Multiple mise files found: ${files.mkString(", ")}. Choose one source.")
    catch case _: IOException => Left(s"Cannot read the mise configuration in '$root'.")

  private def conflicts(root: Path, file: Path): Boolean =
    if Files.notExists(file, LinkOption.NOFOLLOW_LINKS) then false
    else if !regular(root, file) then true
    else
      val config = Toml.parse(Files.readString(file))
      config.hasErrors() || config.contains("tasks")

  private def regular(root: Path, path: Path): Boolean =
    Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) &&
      path.toRealPath() == root.toRealPath().resolve(root.relativize(path))

  private[factory] def parse(source: String, text: String): Either[String, MiseTasks] =
    val result = Toml.parse(text)
    if result.hasErrors() then
      Left(s"Invalid TOML in $source at ${result.errors().get(0).position()}.")
    else
      result.get("tasks") match
        case table: TomlTable =>
          val tasks = Map.newBuilder[String, Task]
          val names = table.keySet().asScala.toList.sorted.iterator
          while names.hasNext do
            val name = names.next()
            if !namePattern.matches(name) then return Left(s"Unsupported task name in $source.")
            val parsed = table.get(java.util.List.of(name)) match
              case spec: TomlTable =>
                for
                  deps <- edges(spec, "depends", name)
                  waits <- edges(spec, "wait_for", name)
                yield
                  val environment = spec.get("env") match
                    case env: TomlTable
                        if env.keySet().asScala.toSet == Set("OPENSPEC_TELEMETRY") &&
                          env.get("OPENSPEC_TELEMETRY") == "0" =>
                      TaskEnvironment.DisableOpenSpecTelemetry
                    case _ => TaskEnvironment.Inherit
                  val allowed =
                    if environment == TaskEnvironment.Inherit then supported else supported + "env"
                  val pins = ToolPin.parse(spec.get("tools"))
                  val post = spec.get("depends_post") match
                    case a: TomlArray if a.size() == 1 =>
                      a.get(0) match
                        case n: String if namePattern.matches(n) => Some(n)
                        case _                                   => None
                    case _ => None
                  val handled = allowed ++ pins.map(_ => "tools") ++ post.map(_ => "depends_post")
                  val extra = spec.keySet().asScala.toSet -- handled
                  val action = if extra.nonEmpty then
                    Action.Unsupported(
                      "task settings: " + extra.toList.sorted
                        .map(_.filterNot(_.isControl))
                        .mkString(", ")
                    )
                  else command(spec.get("run"), deps.nonEmpty)
                  Task(
                    name,
                    deps,
                    waits,
                    action,
                    environment,
                    pins.getOrElse(Nil),
                    post,
                    unsupportedPost = extra.contains("depends_post")
                  )
              case script: String => Right(Task(name, Nil, Nil, command(script, false)))
              case _              => Left(s"Invalid declaration for '$name'.")
            parsed match
              case Right(task) => tasks += name -> task
              case Left(error) => return Left(error)
          Right(MiseTasks(source, tasks.result()))
        case _ => Left(s"No [tasks] table in $source.")

  private def edges(spec: TomlTable, key: String, name: String): Either[String, List[String]] =
    val error = Left(s"Expected literal task names for '$key' in '$name'.")
    spec.get(key) match
      case null             => Right(Nil)
      case array: TomlArray =>
        val entries = array.toList.asScala.toList
        val names = entries.collect { case s: String if namePattern.matches(s) => s }
        if names.size == entries.size then Right(names.distinct) else error
      case _ => error

  // Recognize complete argv shapes. Shell expansion and templates stay with mise.
  private val script = """moonx[ \t]+scripts/[a-zA-Z0-9_-]+\.mbtx(?:[ \t]+[a-zA-Z0-9_./:-]+)*""".r
  private val app = """moon run -q apps/[a-zA-Z0-9_-]+(?:[ \t]+[a-zA-Z0-9_./:-]+)*""".r

  private val zigCross =
    """moonx moonrockz/zig-cross@([0-9]+\.[0-9]+\.[0-9]+) exec (host|linux-x64) -- moonx (scripts/[A-Za-z0-9_-]+\.mbtx)""".r
  private val moonTest =
    """moon test (tests/[a-zA-Z0-9_-]+) --deny-warn --target (js|native|wasm|wasm-gc)""".r

  private def command(value: Any, hasDeps: Boolean): Action = value match
    case "mise tasks"     => Action.ListTasks
    case null if hasDeps  => Action.Group
    case array: TomlArray =>
      val entries = array.toList.asScala.toList
      val commands = entries.flatMap[Invocation](literal)
      if commands.nonEmpty && commands.size == entries.size then Action.Sequence(commands)
      else Action.Unsupported("unsupported command sequence")
    case other => literal(other).getOrElse(Action.Unsupported("requires mise run"))

  private def literal(value: Any): Option[Invocation] = value match
    case s: String => literalString(s)
    case _         => None

  private def literalString(value: String): Option[Invocation] = value match
    case zigCross(version, target, path)    => Some(Action.ZigCross(version, target, path))
    case "openspec validate --all --strict" => Some(Action.OpenSpecValidate)
    case s if moonTest.matches(s)           =>
      val parts = s.split(" ")
      Some(Action.MoonTest(parts(2), parts.last))
    case s if script.matches(s) =>
      val parts = s.split("[ \t]+").toList
      Some(Action.Script(parts(1), parts.drop(2)))
    case s if app.matches(s) =>
      val parts = s.split("[ \t]+").toList
      Some(Action.Application(parts(3), parts.drop(4)))
    case _ => None
