package moonrockz.factory

import caseapp.core.app.{Command, CommandsEntryPoint}
import java.nio.file.{InvalidPathException, Path}
import kyo.{Console, KyoCommand, Sync}

object Main extends CommandsEntryPoint:
  override def progName: String = "auto-mate"
  override def description: String = "Inspect a project's build files without running its build."
  def commands: Seq[Command[?]] = Seq(Inspect)

  final case class InspectOptions()

  object Inspect extends KyoCommand[InspectOptions]:
    override def name: String = "inspect"
    override def help = super.help.copy(argsNameOption = Some("DIRECTORY"))
    override lazy val finalHelp: caseapp.core.help.Help[?] = help.withHelp

    run { (_, remaining) =>
      Sync.defer(inspect(remaining.all.toList)).map {
        case Left(message) => Console.printLineErr(message).andThen(Sync.defer(this.exit(1)))
        case Right(Nil)    => Console.printLine("No recognized build files in this directory.")
        case Right(files)  =>
          Console.printLine(files.map(f => s"${f.name} (${f.tool})").mkString("\n"))
      }
    }

  private def inspect(args: List[String]): Either[String, List[BuildFile]] =
    args match
      case Nil        => BuildFiles.inspect(Path.of("."))
      case List(path) =>
        try BuildFiles.inspect(Path.of(path))
        catch case _: InvalidPathException => Left("Invalid directory path.")
      case _ => Left(s"Usage: $progName ${Inspect.name} [DIRECTORY]")
