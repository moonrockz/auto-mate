# Run lint and validation together

Use one local command to check a change before you push. You can keep
your existing mise tasks, scripts and tool versions while you move the
choice of what runs into Scala.

## Preview your checks

[Stage the CLI](README.md) and open the MoonBit Mission Control checkout.
If the project already has `automate.scala`, use it. Otherwise create this
file at the project root alongside `.config/`.

```scala
import moonrockz.factory.Automation

object MissionControl extends Automation:
  val lint = replace("lint", imported("lint:yaml"), imported("lint:moonbit"))
  val verify = taskGroup("verify", lint, imported("validate"))
```

```sh
auto-mate plan lint
```

Look for both scripts and the tools that belong to YAML lint.

```text
.config/mise/config.toml + automate.scala
lint:yaml  moonx scripts/lint-yaml.mbtx
  tool uv@0.13.10
  tool yamllint@1.38.0
lint:moonbit  moonx scripts/lint-moonbit.mbtx
lint  group
  depends on lint:yaml
  depends on lint:moonbit
Selected: 3. Executed: 0.
```

If you see only `scripts/lint.mbtx`, check the directory and restage
auto-mate. Older launchers read only the mise file.

## Run the group

In a trusted checkout with the pinned tools installed, preview the larger
plan and run it.

```sh
auto-mate plan verify
auto-mate run verify
```

Both lint checks and the full `validate` group share one plan. Each task
appears once, even if two groups need it. Groups add no commands. If a
command fails, the runner stops and returns its exit code. Fix the problem
and rerun the relevant task.

Your usual `mise run lint` and `mise run validate` still work. Mise reads
its own configuration. Keep using those commands to compare results.

## Adapt this to your project

Use a single mise configuration and one optional Scala file named
`automate.scala` or `factory.scala`. Use a regular UTF-8 file up to 64 KiB.
Keep the import and one object extending `Automation`. Pick your own object
name and use simple `val` declarations inside it.

| Expression | Effect in auto-mate |
| --- | --- |
| `imported("test")` | Require a task named `test` in the mise file. |
| `taskGroup("verify", lint, imported("test"))` | Add a new name that selects both dependencies. |
| `extend("test", lint)` | Add lint as a prerequisite. Keep the original command, tools and dependencies. |
| `replace("lint", imported("check"))` | Replace the entire definition of lint with a group. The original script and settings no longer run. |

**Names apply across the graph.** Every reference to an imported name
uses its final definition, including references inside mise dependencies.
To keep the original available in auto-mate, give your new group a fresh
name. To add work before an existing command, use `extend`.

Use literal task names and refer to earlier declarations by their Scala
names. A group selects prerequisites. To make one task depend on another,
declare that dependency explicitly. Check the resulting order with `plan`.

The CLI reads Scala syntax without running the object. It rejects computed
names, arbitrary code, conflicting definitions and unknown imports. Tasks
with a `depends_post` follow-up cannot be extended or replaced. Use
`auto-mate migration --require verify` to check for blocked dependencies
or cycles before switching a caller.
