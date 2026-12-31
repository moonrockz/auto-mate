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
          |tools = { scala = "latest" }
          |run = "moonx scripts/kits.mbtx"
          |[tasks."validate:openspec"]
          |env = { OTHER_SETTING = "0" }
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

  private val validation = project(
    """[tasks.validate]
      |depends = ["validate:openspec", "other"]
      |[tasks."validate:openspec"]
      |env = { OPENSPEC_TELEMETRY = "0" }
      |run = [
      |  "openspec validate --all --strict",
      |  "moon test tests/acceptance --deny-warn --target js",
      |]
      |[tasks.other]
      |run = "moonx scripts/check.mbtx"
      |"""
  )

  "uses the task setting for both validation commands and leaves siblings alone" in {
    inProject { root =>
      Files.createDirectories(root.resolve("tests/acceptance"))
      Files.createFile(Files.createDirectory(root.resolve("scripts")).resolve("check.mbtx"))
      val plan = TaskPlan.select(validation.tasks, "validate").toOption.get
      assert(plan.preview.contains("env OPENSPEC_TELEMETRY=0"))
      val calls = List.newBuilder[List[String]]
      val result = LocalRunner.execute(root, plan, Nil) { (_, argv) =>
        calls += argv
        0
      }
      val base = List("mise", "exec", "--")
      val scoped = base ++ List("/usr/bin/env", "OPENSPEC_TELEMETRY=0")
      if Files.isExecutable(java.nio.file.Path.of("/usr/bin/env")) then
        assert(result.isRight)
        assert(
          calls.result() == List(
            scoped ++ List("openspec", "validate", "--all", "--strict"),
            scoped ++ List("moon", "test", "tests/acceptance", "--deny-warn", "--target", "js"),
            base ++ List("moonx", "scripts/check.mbtx")
          )
        )
      else
        assert(result.isLeft)
        assert(calls.result().isEmpty)
    }
  }

  "refuses missing acceptance tests before any command and blocks the parent group" in {
    inProject { root =>
      Files.createFile(Files.createDirectory(root.resolve("scripts")).resolve("check.mbtx"))
      val rows = Migration.assess(root, validation)
      assert(
        Migration.unmet(rows, List("validate", "other", "validate:openspec")) == List(
          "validate",
          "validate:openspec"
        )
      )
      val plan = TaskPlan.select(validation.tasks, "validate").toOption.get
      assert(LocalRunner.execute(root, plan, Nil)((_, _) => sys.error("started")).isLeft)
    }
  }

  "keeps environment overrides, templates and other command forms out of the runner" in {
    val tasks = project(
      """[tasks]
        |other = { env={OPENSPEC_TELEMETRY="0",OTHER="private"}, run="openspec validate --all --strict" }
        |template = { env={OPENSPEC_TELEMETRY="{{secret}}"}, run="openspec validate --all --strict" }
        |enabled = { env={OPENSPEC_TELEMETRY="1"}, run="openspec validate --all --strict" }
        |shell = "openspec validate --all --strict && echo oops"
        |escape = "moon test tests/../outside --deny-warn --target js"
        |unknown = "moon test tests/spec --deny-warn --target unknown"
        |"""
    )
    assert(tasks.tasks.values.forall(_.action.isInstanceOf[Action.Unsupported]))
    assert(!tasks.listing.contains("private"))
    assert(!tasks.listing.contains("secret"))
  }
