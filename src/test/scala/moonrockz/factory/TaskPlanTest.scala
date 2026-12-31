package moonrockz.factory

import kyo.test.*

class TaskPlanTest extends Test[Any]:
  private def plan(text: String, task: String) =
    MiseTasks.parse("mise.toml", text.stripMargin).flatMap(m => TaskPlan.select(m.tasks, task))

  private val check =
    """[tasks."validate:web-assets"]
      |wait_for = ["validate:packages", "validate:versions", "openspec:check"]
      |run = "moonx scripts/web-assets.mbtx --check"
      |"""

  "ordering constraints alone select no extra work" in {
    val result = plan(check, "validate:web-assets").toOption.get
    assert(result.steps.map(_.name) == List("validate:web-assets"))
    assert(result.preview.contains("moonx scripts/web-assets.mbtx --check"))
    assert(result.preview.contains("wait_for validate:packages (not selected)"))
    assert(result.preview.endsWith("Selected: 1. Executed: 0."))
  }

  "selected waits order the plan and shared dependencies run once" in {
    val text = check + """[tasks."validate:packages"]
      |depends = ["shared"]
      |run = "moonx scripts/packages.mbtx"
      |[tasks.second]
      |depends = ["shared"]
      |run = "moonx scripts/second.mbtx"
      |[tasks.shared]
      |run = "moonx scripts/shared.mbtx"
      |[tasks.validate]
      |depends = ["validate:web-assets", "validate:packages", "second"]
      |"""
    val result = plan(text, "validate").toOption.get
    assert(
      result.steps.map(_.name) == List(
        "shared",
        "validate:packages",
        "second",
        "validate:web-assets",
        "validate"
      )
    )
    assert(result.preview.contains("wait_for validate:packages (selected)"))
  }

  "reports missing dependencies, invalid declarations and cycles" in {
    assert(plan("[tasks.x]\ndepends=['missing']", "x").isLeft)
    assert(plan("[tasks.x]\ndepends='missing'", "x").isLeft)
    assert(plan("[tasks.x]\ndepends=['y']\n[tasks.y]\nwait_for=['x']", "x").isLeft)
    assert(plan("[tasks.x]\ndepends=['x']", "x").isLeft)
    assert(plan("[tasks.", "x").isLeft)
  }

  "lists unsupported tasks without interpreting shell syntax or task settings" in {
    val text = """[tasks]
      |"tool.v1" = "moonx scripts/test.mbtx && echo surprise"
      |array = {run=["moonx scripts/test.mbtx", "echo surprise"]}
      |template = {run="moonx scripts/test.mbtx {{env}}"}
      |custom = {run="moonx scripts/test.mbtx", tools={uv="latest"}}
      |"""
    val tasks = MiseTasks.parse("mise.toml", text.stripMargin).toOption.get
    assert(tasks.listing.linesIterator.drop(1).forall(_.contains("preview only")))
    assert(tasks.listing.contains("tool.v1"))
    assert(!tasks.listing.contains("surprise"))
  }
