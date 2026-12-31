package moonrockz.factory

import java.nio.file.Files
import kyo.test.*
import TestProject.inProject

class MigrationTest extends Test[Any]:
  private def project(text: String) =
    MiseTasks.parse("mise.toml", text.stripMargin).toOption.get

  private val sequence = project(
    """[tasks."openspec:check"]
      |run = [
      |  "moon run -q apps/tools -- openspec check --bundle first",
      |  "moon run -q apps/tools -- openspec check --bundle second",
      |]
      |"""
  )

  "reports all blockers in the closure without pulling in inactive waits" in {
    inProject { root =>
      val tasks = project(
        """[tasks.validate]
          |depends = ["checks", "nested"]
          |[tasks.nested]
          |depends = ["extension:kits", "validate:openspec"]
          |[tasks."extension:kits"]
          |tools = { scala = "3" }
          |run = "moonx scripts/kits.mbtx"
          |[tasks."validate:openspec"]
          |env = { OPENSPEC_TELEMETRY = "0" }
          |run = "openspec validate --strict"
          |[tasks.checks]
          |wait_for = ["validate:openspec"]
          |run = "moonx scripts/checks.mbtx"
          |"""
      )
      Files.createFile(Files.createDirectory(root.resolve("scripts")).resolve("checks.mbtx"))
      val rows = Migration.assess(root, tasks)
      assert(rows.map(_.target) == tasks.tasks.keys.toList.sorted)
      assert(rows.filter(_.candidate).map(_.target) == List("checks"))
      val group = rows.find(_.target == "validate").get
      assert(
        group.blockers == List(
          "via extension:kits (task settings: tools)",
          "via validate:openspec (task settings: env)"
        )
      )
      assert(
        Migration.unmet(rows, List("validate", "checks", "removed")) == List("validate", "removed")
      )
      assert(Migration.report(tasks, rows).contains("Candidates: 1. Blocked: 4. Executed: 0."))
    }
  }

  "a missing dependency, a cycle or a missing file blocks only affected targets" in {
    inProject { root =>
      val tasks = project(
        """[tasks]
          |first = {depends=["absent"]}
          |second = {depends=["second"]}
          |third = "moonx scripts/missing.mbtx"
          |fourth = "moon run -q apps/tools -- factory health"
          |"""
      )
      Files.createDirectories(root.resolve("apps/tools"))
      val rows = Migration.assess(root, tasks)
      val report = Migration.report(tasks, rows)
      assert(rows.filter(_.candidate).map(_.target) == List("fourth"))
      assert(report.contains("Unknown task 'absent'"))
      assert(report.contains("cycle"))
      assert(report.contains("scripts/missing.mbtx"))
    }
  }

  "runs bundle checks in declaration order and stops at the first failure" in {
    inProject { root =>
      Files.createDirectories(root.resolve("apps/tools"))
      val plan = TaskPlan.select(sequence.tasks, "openspec:check").toOption.get
      assert(
        plan.preview.contains(
          "first\n  then moon run -q apps/tools -- openspec check --bundle second"
        )
      )
      val success = List.newBuilder[String]
      val ok = LocalRunner.execute(root, plan, Nil) { (_, argv) =>
        success += argv.last
        0
      }
      assert(ok.isRight)
      assert(success.result() == List("first", "second"))
      val failure = List.newBuilder[String]
      val failed = LocalRunner.execute(root, plan, Nil) { (_, argv) =>
        failure += argv.last
        17
      }
      assert(failed.left.toOption.get.status == 17)
      assert(failure.result() == List("first"))
      assert(
        LocalRunner.execute(root, plan, List("--other"))((_, _) => sys.error("started")).isLeft
      )
    }
  }

  "preflights every command before launching the first one" in {
    inProject { root =>
      Files.createDirectories(root.resolve("apps/tools"))
      val tasks = project(
        """[tasks]
          |missing = {run=["moon run -q apps/tools", "moonx scripts/missing.mbtx"]}
          |shell = {run=["moon run -q apps/tools", "moonx scripts/test.mbtx && echo unsafe"]}
          |empty = {run=[]}
          |"""
      )
      assert(Migration.assess(root, tasks).forall(!_.candidate))
      val results = tasks.tasks.keys.toList.map { name =>
        val plan = TaskPlan.select(tasks.tasks, name).toOption.get
        LocalRunner.execute(root, plan, Nil)((_, _) => sys.error("started"))
      }
      assert(results.forall(_.isLeft))
    }
  }
