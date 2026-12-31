package moonrockz.factory

import java.nio.file.Path

/** A candidate still needs a behavioral comparison with its original runner. */
final case class Migration(target: String, blockers: List[String]):
  def candidate: Boolean = blockers.isEmpty

object Migration:
  def assess(root: Path, project: MiseTasks): List[Migration] =
    val issues =
      project.tasks.view.mapValues(task => LocalRunner.prepare(root, task).left.toOption).toMap
    project.tasks.keys.toList.sorted.map { name =>
      val blockers = TaskPlan.select(project.tasks, name) match
        case Left(error) => List(error)
        case Right(plan) =>
          plan.steps.flatMap { task =>
            issues(task.name).map { reason =>
              if task.name == name then reason else s"via ${task.name} ($reason)"
            }
          }
      Migration(name, blockers)
    }

  def report(project: MiseTasks, rows: List[Migration]): String =
    val (candidates, blocked) = rows.partition(_.candidate)
    val heading = List(
      s"${project.source} (${rows.size} tasks)",
      s"Candidates: ${candidates.size}. Blocked: ${blocked.size}. Executed: 0.",
      "Static checks only. Verify tools, script behavior and outputs before switching runners."
    )
    val gaps = blocked.map(row => s"  ${row.target}  ${row.blockers.mkString(", ")}")
    def section(title: String, lines: List[String]) =
      if lines.isEmpty then Nil else List("", title) ++ lines
    (heading ++ section("Blocked", gaps) ++
      section("Candidates for comparison", candidates.map(row => s"  ${row.target}")))
      .mkString("\n")

  def unmet(rows: List[Migration], required: List[String]): List[String] =
    val candidates = rows.iterator.filter(_.candidate).map(_.target).toSet
    required.distinct.filterNot(candidates)
