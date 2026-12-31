package moonrockz.factory

import caseapp.core.app.{Command, CommandsEntryPoint}
import java.nio.file.{InvalidPathException, Path}
import kyo.{Console, KyoCommand, Sync}

object Main extends CommandsEntryPoint:
  override def progName: String = "auto-mate"
  override def description: String = "Inspect projects, preview dependencies and run local tasks."
  def commands: Seq[Command[?]] = Seq(Inspect, Tasks, Plan, Run, MigrationCommand)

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

  final case class TaskOptions()

  abstract class TaskCommand(command: String, usage: String) extends KyoCommand[TaskOptions]:
    override def name: String = command
    override def help = super.help.copy(argsNameOption = Some(usage))
    override lazy val finalHelp: caseapp.core.help.Help[?] = help.withHelp

    private def invoke(
        positional: List[String],
        args: List[String]
    ): Either[RunFailure, Option[String]] =
      val invalid = Left(RunFailure(s"Usage: $progName $command $usage"))
      try
        def project(
            paths: List[String]
        )(action: (Path, MiseTasks) => Either[RunFailure, Option[String]]) =
          if paths.size > 1 then invalid
          else
            val root = Path.of(paths.headOption.getOrElse("."))
            ProjectTasks.read(root).left.map(RunFailure(_)).flatMap(action(root, _))

        (this, positional, args) match
          case (Tasks, paths, Nil) => project(paths)((_, tasks) => Right(Some(tasks.listing)))
          case (Plan, target :: paths, Nil) =>
            project(paths) { (_, tasks) =>
              TaskPlan.select(tasks.tasks, target).left.map(RunFailure(_)).map { plan =>
                Some(s"${tasks.source}\n${plan.preview}")
              }
            }
          case (Run, target :: paths, extra) =>
            project(paths) { (root, tasks) =>
              for
                plan <- TaskPlan.select(tasks.tasks, target).left.map(RunFailure(_))
                _ <- LocalRunner.run(root, plan, extra)
              yield None
            }
          case _ => invalid
      catch case _: InvalidPathException => Left(RunFailure("Invalid directory path."))

    run { (_, remaining) =>
      Sync.defer(invoke(remaining.remaining.toList, remaining.unparsed.toList)).map {
        case Left(error) =>
          Console.printLineErr(error.message).andThen(Sync.defer(this.exit(error.status)))
        case Right(Some(output)) => Console.printLine(output)
        case Right(None)         => ()
      }
    }

  object Tasks extends TaskCommand("tasks", "[DIRECTORY]")
  object Plan extends TaskCommand("plan", "TASK [DIRECTORY]")
  object Run extends TaskCommand("run", "TASK [DIRECTORY] [-- ARGS...]")

  final case class MigrationOptions(require: List[String] = Nil)

  object MigrationCommand extends KyoCommand[MigrationOptions]:
    override def name: String = "migration"
    override def help = super.help.copy(argsNameOption = Some("DIRECTORY"))
    override lazy val finalHelp: caseapp.core.help.Help[?] = help.withHelp

    run { (options, remaining) =>
      Sync
        .defer {
          remaining.all.toList match
            case Nil | List(_) =>
              try
                val root = Path.of(remaining.all.headOption.getOrElse("."))
                ProjectTasks.read(root).map { project =>
                  val rows = Migration.assess(root, project)
                  Migration.report(project, rows) -> Migration.unmet(rows, options.require)
                }
              catch case _: InvalidPathException => Left("Invalid directory path.")
            case _ => Left("Usage: auto-mate migration [DIRECTORY] [--require TASK]...")
        }
        .map {
          case Left(error)          => Console.printLineErr(error).andThen(Sync.defer(this.exit(1)))
          case Right((report, Nil)) => Console.printLine(report)
          case Right((report, missing)) =>
            Console
              .printLine(report)
              .andThen(
                Console
                  .printLineErr(s"Required tasks blocked or absent: ${missing.mkString(", ")}.")
              )
              .andThen(Sync.defer(this.exit(1)))
        }
    }
