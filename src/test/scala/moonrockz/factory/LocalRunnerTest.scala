package moonrockz.factory

import java.nio.file.Files
import kyo.test.*
import TestProject.inProject

class LocalRunnerTest extends Test[Any]:
  private val fixture =
    """[tasks."web:assets"]
      |run = "moonx scripts/web-assets.mbtx"
      |[tasks."web:bundle"]
      |depends = ["web:assets"]
      |run = "moonx scripts/web-bundle.mbtx"
      |""".stripMargin

  private def plan(text: String) =
    val tasks = MiseTasks.parse("mise.toml", text).toOption.get
    TaskPlan.select(tasks.tasks, "web:bundle").toOption.get

  "loads the project config, tolerates local environment and refuses ambiguous task sources" in {
    inProject { root =>
      val folder = Files.createDirectories(root.resolve(".config/mise"))
      Files.writeString(folder.resolve("config.toml"), fixture)
      val local = folder.resolve("config.local.toml")
      Files.writeString(local, "[env]\nFOO='bar'")
      assert(MiseTasks.read(root).toOption.get.source == ".config/mise/config.toml")
      Files.writeString(local, fixture)
      assert(MiseTasks.read(root).isLeft)
      Files.delete(local)
      Files.writeString(root.resolve("mise.toml"), fixture)
      assert(MiseTasks.read(root).isLeft)
    }
  }

  "runs prerequisites once and passes extra arguments literally to the target alone" in {
    inProject { root =>
      val scripts = Files.createDirectory(root.resolve("scripts"))
      Files.createFile(scripts.resolve("web-assets.mbtx"))
      Files.createFile(scripts.resolve("web-bundle.mbtx"))
      val calls = List.newBuilder[List[String]]
      val extra = List("two words", "--json", "$(no)")
      val result = LocalRunner.execute(root, plan(fixture), extra) { (_, argv) =>
        calls += argv
        0
      }
      val prefix = List("mise", "exec", "--", "moonx")
      assert(result == Right(()))
      assert(
        calls.result() == List(
          prefix :+ "scripts/web-assets.mbtx",
          prefix ++ List("scripts/web-bundle.mbtx") ++ extra
        )
      )
    }
  }

  "refuses missing scripts and unsupported settings before the first step" in {
    inProject { root =>
      Files.createFile(Files.createDirectory(root.resolve("scripts")).resolve("web-assets.mbtx"))
      val missing = LocalRunner.execute(root, plan(fixture), Nil)((_, _) => sys.error("started"))
      val blocked = LocalRunner.execute(root, plan(fixture + "env = { A='b' }"), Nil)((_, _) =>
        sys.error("started")
      )
      assert(missing.isLeft)
      assert(blocked.isLeft)
    }
  }

  "preserves failure status and never retries or falls back" in {
    inProject { root =>
      val scripts = Files.createDirectory(root.resolve("scripts"))
      Files.createFile(scripts.resolve("web-assets.mbtx"))
      Files.createFile(scripts.resolve("web-bundle.mbtx"))
      val calls = List.newBuilder[String]
      val result = LocalRunner.execute(root, plan(fixture), Nil) { (name, _) =>
        calls += name
        17
      }
      assert(result.left.toOption.get.status == 17)
      assert(calls.result() == List("web:assets"))
    }
  }

  "previews and runs the factory CLI with the same arguments" in {
    inProject { root =>
      val text = """[tasks."factory:health"]
        |run = "moon run -q apps/tools -- factory health"
        |""".stripMargin
      val tasks = MiseTasks.parse("mise.toml", text).toOption.get
      val selected = TaskPlan.select(tasks.tasks, "factory:health").toOption.get
      val missing = LocalRunner.execute(root, selected, Nil)((_, _) => sys.error("started"))
      assert(missing.isLeft)
      Files.createDirectories(root.resolve("apps/tools"))
      val calls = List.newBuilder[List[String]]
      val result = LocalRunner.execute(root, selected, List("--json")) { (_, argv) =>
        calls += argv
        0
      }
      assert(result == Right(()))
      assert(selected.preview.contains("moon run -q apps/tools -- factory health"))
      assert(
        calls.result() == List(
          List(
            "mise",
            "exec",
            "--",
            "moon",
            "run",
            "-q",
            "apps/tools",
            "--",
            "factory",
            "health",
            "--json"
          )
        )
      )
    }
  }
