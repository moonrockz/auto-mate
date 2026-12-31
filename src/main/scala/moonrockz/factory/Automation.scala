package moonrockz.factory

/** The same declarations can be compiled in a Scala library or read as data by the CLI. */
trait Automation:
  export Automation.{imported, taskGroup, extend, replace}

object Automation:
  sealed trait Ref:
    def name: String

  final case class Imported(name: String) extends Ref
  enum Operation:
    case Group, Extend, Replace
  final case class Definition(operation: Operation, name: String, dependencies: List[Ref])
      extends Ref

  def imported(name: String): Imported = Imported(name)
  def taskGroup(name: String, first: Ref, rest: Ref*): Definition =
    Definition(Operation.Group, name, first :: rest.toList)
  def extend(name: String, first: Ref, rest: Ref*): Definition =
    Definition(Operation.Extend, name, first :: rest.toList)
  def replace(name: String, first: Ref, rest: Ref*): Definition =
    Definition(Operation.Replace, name, first :: rest.toList)

  /** Resolve against one snapshot. Existing edges follow the effective task by name. */
  def compose(
      base: Map[String, Task],
      definitions: List[Definition]
  ): Either[String, Map[String, Task]] =
    var tasks = base
    var bound = Map.empty[String, Definition]
    val pending = definitions.iterator
    while pending.hasNext do
      val d = pending.next()
      val name = d.name
      if !MiseTasks.namePattern.matches(name) then return Left("Invalid task name.")
      if bound.contains(name) then return Left(s"Duplicate definition of '$name'.")
      if d.dependencies.isEmpty then return Left(s"Expected dependencies for '$name'.")
      val deps = d.dependencies.iterator
      while deps.hasNext do
        deps.next() match
          case Imported(n) if !MiseTasks.namePattern.matches(n) =>
            return Left(s"Invalid imported task name in '$name'.")
          case Imported(n) if !base.contains(n) => return Left(s"Unknown import '$n' in '$name'.")
          case ref: Definition if !bound.get(ref.name).exists(_ eq ref) =>
            return Left(s"Unknown definition '${ref.name}' in '$name'.")
          case _ => ()
      val edges = d.dependencies.map(_.name).distinct
      val task = (d.operation, base.get(name)) match
        case (Operation.Group, Some(_)) =>
          return Left(s"'$name' already exists. Use extend or replace explicitly.")
        case (Operation.Group, None) => Task(name, edges, Nil, Action.Group)
        case (_, None)               => return Left(s"Unknown imported task '$name'.")
        case (_, Some(old)) if old.post.nonEmpty || old.unsupportedPost =>
          return Left(s"Cannot change '$name' with depends_post.")
        case (Operation.Extend, Some(old)) => old.copy(depends = (old.depends ++ edges).distinct)
        case (Operation.Replace, Some(_))  => Task(name, edges, Nil, Action.Group)
      tasks = tasks.updated(name, task)
      bound = bound.updated(name, d)
    Right(tasks)
