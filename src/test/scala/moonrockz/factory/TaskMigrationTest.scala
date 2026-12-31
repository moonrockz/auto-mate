package moonrockz.factory

import java.nio.file.Files
import kyo.test.*
import TestProject.inProject

class TaskMigrationTest extends Test[Any]:
  private def parse(text: String) =
    MiseTasks.parse("mise.toml", text.stripMargin).toOption.get

  private def plan(text: String) = TaskPlan.select(parse(text).tasks, "target").toOption.get

  "limits tool pins to each command in the declaring task" in {
    inProject { root =>
      Files.createFile(Files.createDirectory(root.resolve("scripts")).resolve("test.mbtx"))
      val selected = plan("""[tasks.pre]
        |run = "moonx scripts/test.mbtx"
        |[tasks.target]
        |depends = ["pre"]
        |tools = { "github:WebAssembly/binaryen" = { version = "126", version_prefix = "version_" }, java = "microsoft-25.0.5.1", "npm:typescript" = "5.9.3" }
        |run = ["moonx scripts/test.mbtx one", "moonx scripts/test.mbtx two"]
        |""")
      val calls = List.newBuilder[List[String]]
      val result = LocalRunner.execute(root, selected, Nil) { (_, argv) =>
        calls += argv
        0
      }
      val binaryen = "github:WebAssembly/binaryen[version_prefix=version_]@126"
      val pinned = List(
        "mise",
        "exec",
        binaryen,
        "java@microsoft-25.0.5.1",
        "npm:typescript@5.9.3",
        "--",
        "moonx",
        "scripts/test.mbtx"
      )
      assert(selected.preview.contains(s"tool $binaryen"))
      assert(result.isRight)
      assert(
        calls.result() == List(
          List("mise", "exec", "--", "moonx", "scripts/test.mbtx"),
          pinned :+ "one",
          pinned :+ "two"
        )
      )
    }
  }

  "rejects the entire tool request for unsafe names, templates, options or floating versions" in {
    val tasks = parse("""[tasks]
      |flag = { run="openspec validate --all --strict", tools={ "--help"="1" } }
      |dynamic = { run="openspec validate --all --strict", tools={ java="{{env.JAVA}}" } }
      |bad = { run="openspec validate --all --strict", tools={ uv="0.13.10", other="latest" } }
      |options = { run="openspec validate --all --strict", tools={ "github:x/y"={ version="1", version_prefix="v", extra=true } } }
      |unsafe = { run="openspec validate --all --strict", tools={ "github:x/y"={ version="1", version_prefix="],other=" } } }
      |""")
    assert(tasks.listing.linesIterator.drop(1).forall(_.contains("preview only")))
  }

  "checks the Zig delegate and preserves both argument boundaries" in {
    inProject { root =>
      val selected = plan("""[tasks]
        |target = "moonx moonrockz/zig-cross@0.4.1 exec linux-x64 -- moonx scripts/build.mbtx"
        |""")
      val args = List("two words", "$(no)")
      assert(LocalRunner.execute(root, selected, args)((_, _) => fail("missing script")).isLeft)
      Files.createFile(Files.createDirectory(root.resolve("scripts")).resolve("build.mbtx"))
      val calls = List.newBuilder[List[String]]
      val result = LocalRunner.execute(root, selected, args) { (_, argv) =>
        calls += argv
        0
      }
      assert(result.isRight)
      assert(
        calls.result() == List(
          List(
            "mise",
            "exec",
            "--",
            "moonx",
            "moonrockz/zig-cross@0.4.1",
            "exec",
            "linux-x64",
            "--",
            "moonx",
            "scripts/build.mbtx"
          ) ++ args
        )
      )
      assert(parse("""[tasks]
        |shell = "moonx moonrockz/zig-cross@0.4.1 exec host -- moonx scripts/build.mbtx && echo bad"
        |""").listing.contains("preview only"))
    }
  }

  "delegates only the literal task listing and rejects extra arguments" in {
    inProject { root =>
      val selected = plan("[tasks]\ntarget='mise tasks'")
      assert(LocalRunner.prepare(root, selected.target) == Right(List(List("mise", "tasks"))))
      assert(
        LocalRunner.execute(root, selected, List("--help"))((_, _) => fail("extra argument")).isLeft
      )
    }
  }

  private val sync = """[tasks.target]
    |run = "moonx scripts/sync.mbtx"
    |depends_post = ["embed"]
    |[tasks.embed]
    |run = "moonx scripts/embed.mbtx"
    |"""

  "preflights the post task, forwards arguments only to sync and preserves the first failure" in {
    inProject { root =>
      val selected = plan(sync)
      val scripts = Files.createDirectory(root.resolve("scripts"))
      Files.createFile(scripts.resolve("sync.mbtx"))
      assert(selected.preview.contains("depends_post embed (also on failure)"))
      assert(LocalRunner.execute(root, selected, Nil)((_, _) => fail("missing post script")).isLeft)
      Files.createFile(scripts.resolve("embed.mbtx"))
      def trial(main: Int, post: Int) =
        val calls = List.newBuilder[(String, String)]
        val result = LocalRunner.execute(root, selected, List("--input")) { (name, argv) =>
          calls += name -> argv.last
          if name == "target" then main else post
        }
        (calls.result(), result.left.toOption.map(_.status))
      val expected = List("target" -> "--input", "embed" -> "scripts/embed.mbtx")
      assert(trial(0, 0) == (expected, None))
      assert(trial(7, 0) == (expected, Some(7)))
      assert(trial(0, 6) == (expected, Some(6)))
      assert(trial(7, 6) == (expected, Some(7)))
      val failedLaunch = LocalRunner.execute(root, selected, Nil) { (name, _) =>
        if name == "embed" then throw new AssertionError("post ran after a launch failure")
        throw new java.io.IOException()
      }
      assert(failedLaunch.isLeft)
      val failedPost = LocalRunner.execute(root, selected, Nil) { (name, _) =>
        if name == "embed" then throw new java.io.IOException()
        7
      }
      assert(failedPost.left.toOption.map(_.status).contains(7))
    }
  }

  "refuses missing, cyclic, nested and multiple post tasks" in {
    inProject { root =>
      val scripts = Files.createDirectory(root.resolve("scripts"))
      Files.createFile(scripts.resolve("sync.mbtx"))
      Files.createFile(scripts.resolve("embed.mbtx"))
      def blocked(text: String, name: String = "target") =
        Migration.assess(root, parse(text)).exists(row => row.target == name && !row.candidate)
      assert(!blocked(sync))
      assert(blocked(sync.replace("[\"embed\"]", "[\"missing\"]")))
      assert(blocked(sync.replace("[\"embed\"]", "[\"target\"]")))
      assert(blocked(sync.replace("[\"embed\"]", "[\"embed\",\"embed\"]")))
      assert(blocked(sync + "depends_post=['target']"))
      assert(blocked(sync + "[tasks.outer]\ndepends=['target']", "outer"))
    }
  }
