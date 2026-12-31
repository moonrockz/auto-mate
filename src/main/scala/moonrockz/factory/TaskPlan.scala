package moonrockz.factory

import scala.collection.mutable

type Invocation = Action.Script | Action.Application | Action.OpenSpecValidate.type |
  Action.MoonTest

enum Action:
  case Script(path: String, args: List[String])
  case Application(path: String, args: List[String])
  case OpenSpecValidate
  case MoonTest(path: String, backend: String)
  case Sequence(commands: List[Invocation])
  case Group
  case Unsupported(reason: String)

  def preview: String = this match
    case Action.Script(path, args)      => ("moonx" :: path :: args).mkString(" ")
    case Action.Application(path, args) => ("moon run -q" :: path :: args).mkString(" ")
    case Action.OpenSpecValidate        => "openspec validate --all --strict"
    case Action.MoonTest(path, backend) => s"moon test $path --deny-warn --target $backend"
    case Action.Sequence(commands)      => commands.map(_.preview).mkString("\n  then ")
    case Action.Group                   => "group"
    case Action.Unsupported(reason)     => s"preview only ($reason)"

enum TaskEnvironment:
  case Inherit, DisableOpenSpecTelemetry

final case class Task(
    name: String,
    depends: List[String],
    waitFor: List[String],
    action: Action,
    environment: TaskEnvironment = TaskEnvironment.Inherit
)

final case class TaskPlan private (steps: List[Task]):
  def preview: String =
    val selected = steps.iterator.map(_.name).toSet
    val lines = steps.flatMap { task =>
      val settings = task.environment match
        case TaskEnvironment.Inherit                  => Nil
        case TaskEnvironment.DisableOpenSpecTelemetry => List("  env OPENSPEC_TELEMETRY=0")
      List(s"${task.name}  ${task.action.preview}") ++ settings ++
        task.depends.map(name => s"  depends on $name") ++
        task.waitFor.map { name =>
          val state = if selected(name) then "selected" else "not selected"
          s"  wait_for $name ($state)"
        }
    }
    (lines :+ s"Selected: ${steps.size}. Executed: 0.").mkString("\n")

object TaskPlan:
  /** Select by dependency first. Only then do we know which ordering edges apply. */
  def select(tasks: Map[String, Task], target: String): Either[String, TaskPlan] =
    val selected = mutable.LinkedHashSet.empty[String]
    val queue = mutable.Queue(target)
    while queue.nonEmpty do
      val name = queue.dequeue()
      if selected.add(name) then
        tasks.get(name) match
          case None       => return Left(s"Unknown task '$name'. Check the tasks list.")
          case Some(task) => queue.enqueueAll(task.depends)

    val waiting = mutable.Map.empty[String, Int]
    val followers = mutable.Map.empty[String, mutable.ListBuffer[String]]
    val ready = mutable.Queue.empty[String]
    selected.foreach { name =>
      val task = tasks(name)
      val edges = (task.depends ++ task.waitFor.filter(selected)).distinct
      if edges.isEmpty then ready.enqueue(name)
      else
        waiting(name) = edges.size
        edges.foreach { edge =>
          followers.getOrElseUpdate(edge, mutable.ListBuffer.empty) += name
        }
    }

    val steps = List.newBuilder[Task]
    while ready.nonEmpty do
      val name = ready.dequeue()
      steps += tasks(name)
      followers
        .get(name)
        .foreach(_.foreach { next =>
          waiting(next) -= 1
          if waiting(next) == 0 then ready.enqueue(next)
        })
    val blocked = selected.filter(name => waiting.getOrElse(name, 0) > 0)
    if blocked.nonEmpty then
      Left(s"Dependency or ordering cycle blocks: ${blocked.mkString(", ")}.")
    else Right(new TaskPlan(steps.result()))
