package moonrockz.factory

import java.nio.file.Files
import kyo.test.*
import TestProject.inProject

class CompositionTest extends Test[Any]:
  private val mise = """[tasks]
    |lint = "moonx scripts/old.mbtx"
    |yaml = {run="moonx scripts/yaml.mbtx", tools={uv="0.13.10"}}
    |check = "moonx scripts/check.mbtx"
    |validate = {depends=["check", "yaml"]}
    |other = {depends=["lint"]}
    |multi = {run="mise tasks", depends_post=["check", "yaml"]}
    |sync = {run="moonx scripts/sync.mbtx",depends_post=["check"]}
    |""".stripMargin
  private val base = MiseTasks.parse("mise.toml", mise).toOption.get.tasks
  private val header = """import moonrockz.factory.Automation
    |object Example extends Automation:
    |  """.stripMargin
  private val sample = header +
    """val lint = replace("lint", imported("yaml"), imported("check"))
      |  val verify = taskGroup("verify", lint, imported("validate"))
      |""".stripMargin

  private def resolve(line: String) =
    ProjectTasks.parse(header + line).flatMap(Automation.compose(base, _))

  "the static reader and compiled definitions share a graph and run each command once" in {
    object Example extends Automation:
      val lint = replace("lint", imported("yaml"), imported("check"))
      val verify = taskGroup("verify", lint, imported("validate"))
    inProject { root =>
      Files.writeString(root.resolve("mise.toml"), mise)
      Files.writeString(root.resolve("automate.scala"), sample)
      val scripts = Files.createDirectory(root.resolve("scripts"))
      Files.createFile(scripts.resolve("yaml.mbtx"))
      Files.createFile(scripts.resolve("check.mbtx"))
      val project = ProjectTasks.read(root).toOption.get
      assert(Automation.compose(base, List(Example.lint, Example.verify)) == Right(project.tasks))
      assert(project.listing.contains("verify"))
      assert(Migration.unmet(Migration.assess(root, project), List("verify")).isEmpty)
      val plan = TaskPlan.select(project.tasks, "verify").toOption.get
      assert(plan.preview.contains("tool uv@0.13.10"))
      assert(!plan.preview.contains("old.mbtx"))
      assert(
        TaskPlan.select(project.tasks, "other").toOption.get.steps.contains(project.tasks("lint"))
      )
      val calls = List.newBuilder[String]
      val result = LocalRunner.execute(root, plan, Nil) { (name, _) => calls += name; 0 }
      assert(result.isRight)
      assert(calls.result() == List("yaml", "check"))
      val failure = LocalRunner.execute(root, plan, Nil) { (name, _) =>
        if name == "yaml" then 17 else sys.error("continued")
      }
      assert(failure.left.toOption.exists(_.status == 17))
    }
  }

  "extension retains imported behavior and adds prerequisites" in {
    val tasks = resolve("""val ready = extend("yaml", imported("check"))""").toOption.get
    assert(tasks("yaml") == base("yaml").copy(depends = List("check")))
    assert(TaskPlan.select(tasks, "yaml").toOption.get.steps.map(_.name) == List("check", "yaml"))
  }

  "rejects ambiguous, missing or unsafe declarations" in {
    val invalid = List(
      """val a = taskGroup("lint", imported("check"))""",
      """val a = taskGroup("x", imported("typo"))""",
      """val a = taskGroup("x", later)""",
      """val a = taskGroup("bad name", imported("check"))""",
      """val a = replace("missing", imported("check"))""",
      """val a = extend("multi", imported("yaml"))""",
      """val a = replace("multi", imported("yaml"))""",
      """val a = extend("sync", imported("yaml"))""",
      """val a = replace("sync", imported("yaml"))""",
      """val a = taskGroup("x", imported("check")); val a = taskGroup("y", a)""",
      """val a = taskGroup("x", imported("check")); val b = taskGroup("x", a)""",
      """val a = taskGroup("x")""",
      """val a = taskGroup("x", imported(sys.env("TASK")))""",
      """println("unexpected")""",
      "val a ="
    )
    assert(invalid.forall(line => resolve(line).isLeft))
    assert(
      ProjectTasks.parse(sample.replace("extends Automation:", "extends Automation(1):")).isLeft
    )
    assert(ProjectTasks.parse(sample + "object Other").isLeft)
  }

  "checks cycles after replacing imported dependencies" in {
    val tasks = resolve("""val a = replace("lint", imported("other"))""").toOption.get
    assert(TaskPlan.select(tasks, "lint").left.toOption.exists(_.contains("cycle")))
    assert(TaskPlan.select(tasks, "check").isRight)
  }

  "allows the factory convention and rejects ambiguity or symbolic links" in {
    inProject { root =>
      Files.writeString(root.resolve("mise.toml"), mise)
      assert(ProjectTasks.read(root) == MiseTasks.read(root))
      val file = Files.writeString(root.resolve("factory.scala"), sample)
      assert(ProjectTasks.read(root).toOption.get.tasks.contains("verify"))
      val other = Files.writeString(root.resolve("automate.scala"), sample)
      assert(ProjectTasks.read(root).isLeft)
      Files.delete(other)
      val moved = Files.move(file, root.resolve("external"))
      Files.createSymbolicLink(file, moved)
      assert(ProjectTasks.read(root).isLeft)
    }
  }

  "rejects oversized and malformed files instead of falling back to mise" in {
    inProject { root =>
      Files.writeString(root.resolve("mise.toml"), mise)
      val file = Files.writeString(root.resolve("automate.scala"), sample + " " * 65536)
      assert(ProjectTasks.read(root).isLeft)
      Files.write(file, Array(0xff.toByte))
      assert(ProjectTasks.read(root).isLeft)
    }
  }

  "a missing command blocks the whole group before any execution" in {
    inProject { root =>
      Files.writeString(root.resolve("mise.toml"), mise)
      Files.writeString(root.resolve("automate.scala"), sample)
      Files.createFile(Files.createDirectory(root.resolve("scripts")).resolve("yaml.mbtx"))
      val project = ProjectTasks.read(root).toOption.get
      val plan = TaskPlan.select(project.tasks, "verify").toOption.get
      val failure = LocalRunner.execute(root, plan, Nil)((_, _) => sys.error("started"))
      assert(failure.left.toOption.exists(_.message.contains("check.mbtx")))
      assert(Migration.unmet(Migration.assess(root, project), List("verify")) == List("verify"))
    }
  }
