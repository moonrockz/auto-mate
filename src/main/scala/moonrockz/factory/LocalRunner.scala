package moonrockz.factory

import java.io.IOException
import java.nio.file.{Files, LinkOption, Path}
import scala.jdk.CollectionConverters.*

final case class RunFailure(message: String, status: Int = 1)

object LocalRunner:
  private val marker = "AUTO_MATE_RUNNING"

  def run(root: Path, plan: TaskPlan, args: List[String]): Either[RunFailure, Unit] =
    if sys.env.contains(marker) then Left(RunFailure("Recursive auto-mate run refused."))
    else
      execute(root, plan, args) { (name, argv) =>
        val process = new ProcessBuilder(argv.asJava).directory(root.toFile).inheritIO()
        process.environment().put(marker, name)
        System.err.println(s"Running $name")
        val child = process.start()
        try child.waitFor()
        catch
          case _: InterruptedException =>
            child.destroy()
            Thread.currentThread().interrupt()
            130
      }

  /** Refuse the entire plan before starting a process if any step needs mise task semantics. */
  private[factory] def execute(root: Path, plan: TaskPlan, args: List[String])(
      launch: (String, List[String]) => Int
  ): Either[RunFailure, Unit] =
    val target = plan.steps.last
    if args.nonEmpty && target.action == Action.Group then
      return Left(RunFailure("Cannot pass arguments to a task group."))
    val commands = List.newBuilder[(String, List[String])]
    val steps = plan.steps.iterator
    while steps.hasNext do
      val task = steps.next()
      val extra = if task == target then args else Nil
      val prefix = List("mise", "exec", "--")
      task.action match
        case Action.Group               => ()
        case Action.Unsupported(reason) =>
          return Left(
            RunFailure(s"Cannot run ${task.name} ($reason). Use mise run ${target.name}.")
          )
        case Action.Script(path, arguments) =>
          val file = root.resolve(path)
          if Files.isSymbolicLink(file.getParent) || !Files.isRegularFile(
              file,
              LinkOption.NOFOLLOW_LINKS
            )
          then return Left(RunFailure(s"Expected a regular project script at $path."))
          commands += task.name -> (prefix ++ List("moonx", path) ++ arguments ++ extra)
        case Action.Application(path, arguments) =>
          val folder = root.resolve(path)
          if Files.isSymbolicLink(folder.getParent) || !Files.isDirectory(
              folder,
              LinkOption.NOFOLLOW_LINKS
            )
          then return Left(RunFailure(s"Expected a project directory at $path."))
          commands += task.name -> (prefix ++ List("moon", "run", "-q", path) ++ arguments ++ extra)

    val pending = commands.result().iterator
    while pending.hasNext do
      val (name, argv) = pending.next()
      try
        val status = launch(name, argv)
        if status != 0 then return Left(RunFailure(s"$name failed (exit $status).", status))
      catch
        case _: IOException =>
          return Left(
            RunFailure(s"Cannot start mise for '$name'. Check PATH and the project directory.")
          )
    Right(())
