package moonrockz.factory

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import scala.util.Using
import java.nio.file.{Files, LinkOption, Path}
import scala.meta.*
import Automation.*

object ProjectTasks:
  private val names = List("automate.scala", "factory.scala")

  private val maxBytes = 64 * 1024

  private def readSource(path: Path): Either[String, String] =
    val bytes = Using.resource(Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS))(
      _.readNBytes(maxBytes + 1)
    )
    if bytes.length > maxBytes then Left("Definition file exceeds 64 KiB.")
    else Right(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString)

  def read(root: Path): Either[String, MiseTasks] =
    MiseTasks.read(root).flatMap { base =>
      names.filterNot(n => Files.notExists(root.resolve(n), LinkOption.NOFOLLOW_LINKS)) match
        case Nil        => Right(base)
        case List(name) =>
          val path = root.resolve(name)
          try
            if !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) then
              Left(s"Expected a regular file without symbolic links at $name.")
            else
              val result = for
                text <- readSource(path)
                declarations <- parse(text)
                tasks <- compose(base.tasks, declarations)
              yield MiseTasks(s"${base.source} + $name", tasks)
              result.left.map(reason => s"$name: $reason")
          catch
            case _: IOException        => Left(s"Cannot read $name as UTF-8.")
            case _: StackOverflowError => Left(s"Too much nesting in $name.")
        case _ => Left("Found both automate.scala and factory.scala. Choose one definition file.")
    }

  /** Parse syntax only. Never compile, initialize or invoke the project object. */
  private[factory] def parse(text: String): Either[String, List[Definition]] =
    dialects.Scala3(text).parse[Source] match
      case error: parsers.Parsed.Error => Left(s"Invalid Scala at line ${error.pos.startLine + 1}.")
      case parsers.Parsed.Success(source) =>
        source.stats match
          case List(i: Import, obj: Defn.Object)
              if i.syntax == "import moonrockz.factory.Automation" &&
                obj.mods.isEmpty && obj.templ.inits.map(_.syntax) == List("Automation") &&
                obj.templ.earlyClause.isEmpty && obj.templ.derives.isEmpty &&
                obj.templ.body.selfOpt.isEmpty =>
            body(obj.templ.body.stats)
          case _ =>
            Left("Import moonrockz.factory.Automation and define one object extending Automation.")

  private def body(stats: List[Stat]): Either[String, List[Definition]] =
    if stats.isEmpty then return Left("Expected at least one task definition.")
    var bindings = Map.empty[String, Definition]
    val result = List.newBuilder[Definition]
    val lines = stats.iterator
    while lines.hasNext do
      val stat = lines.next()
      val at = s"Line ${stat.pos.startLine + 1}"
      stat match
        case v: Defn.Val if v.mods.isEmpty && v.decltpe.isEmpty =>
          v.pats match
            case List(Pat.Var(Term.Name(id))) =>
              if bindings.contains(id) || Set("imported", "taskGroup", "extend", "replace")(id) then
                return Left(s"$at: Duplicate or reserved binding '$id'.")
              declaration(v.rhs, bindings) match
                case Left(reason) => return Left(s"$at: $reason")
                case Right(d)     =>
                  bindings = bindings.updated(id, d)
                  result += d
            case _ => return Left(s"$at: Expected a single val name.")
        case _ => return Left(s"$at: Only simple task vals are allowed.")
    Right(result.result())

  private def declaration(
      term: Term,
      bindings: Map[String, Definition]
  ): Either[String, Definition] =
    term match
      case Term.Apply.After_4_6_0(Term.Name(op), Term.ArgClause(Lit.String(name) :: args, None))
          if args.nonEmpty =>
        val operation = op match
          case "taskGroup" => Operation.Group
          case "extend"    => Operation.Extend
          case "replace"   => Operation.Replace
          case _           => return Left(s"Unknown operation '$op'.")
        val dependencies = List.newBuilder[Automation.Ref]
        val it = args.iterator
        while it.hasNext do
          it.next() match
            case Term.Apply
                  .After_4_6_0(Term.Name("imported"), Term.ArgClause(List(Lit.String(n)), None)) =>
              dependencies += imported(n)
            case Term.Name(id) if bindings.contains(id) => dependencies += bindings(id)
            case _ => return Left("Use imported(\"name\") or a previously defined val.")
        Right(Definition(operation, name, dependencies.result()))
      case _ => Left("Expected taskGroup, extend or replace with a literal name and dependencies.")
