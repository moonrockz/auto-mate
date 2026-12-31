package moonrockz.factory

import java.io.IOException
import java.nio.file.{Files, LinkOption, Path}
import scala.jdk.CollectionConverters.*

final case class RunFailure(message: String, status: Int = 1)

object LocalRunner:
  private val marker = "AUTO_MATE_RUNNING"

  private val envTool = Path.of("/usr/bin/env")

  def run(root: Path, plan: TaskPlan, args: List[String]): Either[RunFailure, Unit] =
    if sys.env.contains(marker) then Left(RunFailure("Recursive auto-mate run refused."))
    else
      val scoped = plan.steps
        .filter(t => t.environment != TaskEnvironment.Inherit || t.tools.nonEmpty)
        .map(_.name)
        .toSet
      execute(root, plan, args) { (name, argv) =>
        val process = new ProcessBuilder(argv.asJava).directory(root.toFile).inheritIO()
        process.environment().put(marker, name)
        // env resolves its child on PATH. Prefer the pinned tools over host installations.
        if scoped(name) then process.environment().put("MISE_ACTIVATE_AGGRESSIVE", "1")
        System.err.println(s"Running $name")
        val child = process.start()
        try child.waitFor()
        catch
          case _: InterruptedException =>
            child.destroy()
            Thread.currentThread().interrupt()
            130
      }

  /** The migration report and executor use the same checks, without starting any tools. */
  private[factory] def prepare(root: Path, task: Task): Either[String, List[List[String]]] =
    val base = List("mise", "exec") ++ task.tools.map(_.argument) ++ List("--")
    val prefix = task.environment match
      case TaskEnvironment.Inherit                  => base
      case TaskEnvironment.DisableOpenSpecTelemetry =>
        if !Files.isExecutable(envTool) then return Left("Task environment needs /usr/bin/env.")
        // Apply the task setting after mise has loaded the project environment.
        base ++ List(envTool.toString, "OPENSPEC_TELEMETRY=0")

    def script(path: String, argv: List[String]): Either[String, List[String]] =
      val file = root.resolve(path)
      if Files
          .isSymbolicLink(file.getParent) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
      then Left(s"Expected a regular project script at $path.")
      else Right(prefix ++ argv)

    def invocation(command: Invocation): Either[String, List[String]] =
      command match
        case Action.Script(path, arguments) =>
          script(path, List("moonx", path) ++ arguments)
        case Action.ZigCross(version, target, path) =>
          script(
            path,
            List("moonx", s"moonrockz/zig-cross@$version", "exec", target, "--", "moonx", path)
          )
        case Action.OpenSpecValidate =>
          Right(prefix ++ List("openspec", "validate", "--all", "--strict"))
        case Action.MoonTest(path, backend) =>
          val folder = root.resolve(path)
          if Files.isSymbolicLink(folder.getParent) || !Files.isDirectory(
              folder,
              LinkOption.NOFOLLOW_LINKS
            )
          then Left(s"Expected a test directory at $path.")
          else Right(prefix ++ List("moon", "test", path, "--deny-warn", "--target", backend))
        case Action.Application(path, arguments) =>
          val folder = root.resolve(path)
          if Files.isSymbolicLink(folder.getParent) || !Files.isDirectory(
              folder,
              LinkOption.NOFOLLOW_LINKS
            )
          then Left(s"Expected a project directory at $path.")
          else Right(prefix ++ List("moon", "run", "-q", path) ++ arguments)

    task.action match
      case Action.ListTasks | Action.Group
          if task.tools.nonEmpty || task.environment != TaskEnvironment.Inherit =>
        Left("Cannot apply task settings to a group or task listing.")
      case Action.ListTasks           => Right(List(List("mise", "tasks")))
      case Action.Group               => Right(Nil)
      case Action.Unsupported(reason) => Left(reason)
      case Action.Sequence(commands)  =>
        commands
          .foldLeft[Either[String, List[List[String]]]](Right(Nil)) { (acc, command) =>
            for
              done <- acc
              argv <- invocation(command)
            yield argv :: done
          }
          .map(_.reverse)
      case command: Invocation => invocation(command).map(List(_))

  private[factory] def execute(root: Path, plan: TaskPlan, args: List[String])(
      launch: (String, List[String]) => Int
  ): Either[RunFailure, Unit] =
    val target = plan.target
    if args.nonEmpty then
      target.action match
        case Action.ListTasks => return Left(RunFailure("Task listing accepts no extra arguments."))
        case Action.Group | Action.Sequence(_) =>
          return Left(RunFailure("Extra arguments require a single command."))
        case _ => ()
    val commands = List.newBuilder[(String, List[String])]
    val steps = plan.steps.iterator
    while steps.hasNext do
      val task = steps.next()
      val extra = if task == target then args else Nil
      prepare(root, task) match
        case Left(reason) =>
          return Left(
            RunFailure(
              s"Cannot run ${task.name} ($reason). Check the project or use mise run ${target.name}."
            )
          )
        case Right(calls) => calls.foreach(argv => commands += task.name -> (argv ++ extra))

    val (post, main) =
      commands.result().partition { case (name, _) => plan.post.exists(_.name == name) }
    // Each batch stops at its first nonzero exit. A post task still runs after a
    // failed command, but never after interruption or failure to launch mise.
    var failure = Option.empty[RunFailure]
    val batches = List(main, post).iterator
    while batches.hasNext do
      val pending = batches.next().iterator
      var status = 0
      while pending.hasNext && status == 0 do
        if Thread.currentThread().isInterrupted then
          return Left(failure.getOrElse(RunFailure("Interrupted.", 130)))
        val (name, argv) = pending.next()
        try status = launch(name, argv)
        catch
          case _: IOException =>
            return Left(
              failure.getOrElse(
                RunFailure(
                  s"Cannot start mise for '$name'. Check PATH and the project directory."
                )
              )
            )
        if status != 0 && failure.isEmpty then
          failure = Some(RunFailure(s"$name failed (exit $status).", status))
    failure.toLeft(())
