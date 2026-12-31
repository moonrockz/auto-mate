# Getting started with auto-mate

![The Moonrockz rabbit taps a phone to bring its robot teammate to life](assets/mobile-activation.png)

You’ve changed a Mission Control icon. Does the app still contain the old
version? Preview the check, run it and update the embedded files if needed.

## Build the CLI once

In a trusted [auto-mate checkout](https://github.com/moonrockz/auto-mate),
use JDK 25 and sbt 2.1.2. On macOS or Linux, run these commands.

```sh
sbt stage
export PATH="$PWD/target/auto-mate:$PATH"
auto-mate inspect .
```

Look for `build.sbt (sbt)`. You can now use `auto-mate` from any folder in
this shell. On Windows, run `java -jar target/auto-mate/auto-mate.jar inspect .`
and use the full path to the JAR when you change folders. Keep the adjacent
`lib` directory with the JAR.

## Preview the check

![The Moonrockz rabbit and its robot teammate share a keyboard](assets/pair-programming.png)

Suppose [Mission Control](https://github.com/moonrockz/mission-control)
sits beside auto-mate. Switch to that checkout. These commands work even
without mise or MoonBit installed.

```sh
cd ../mission-control
auto-mate tasks
auto-mate plan validate:web-assets
```

The list helps you find a task by name. The plan shows what it would run.

```text
.config/mise/config.toml
validate:web-assets  moonx scripts/web-assets.mbtx --check
  wait_for validate:packages (not selected)
  wait_for validate:versions (not selected)
  wait_for openspec:check (not selected)
Selected: 1. Executed: 0.
```

Only the asset check is selected. A `wait_for` entry controls order when both
tasks are already in the plan. Try `auto-mate plan web:bundle` to see how
`depends` brings in `web:assets` before the bundle.

## Check the icon

**Run tasks only in a checkout you trust.** Tasks can change files and access
your environment. Follow Mission Control’s setup instructions to install its
pinned tools with mise first.

```sh
auto-mate run validate:web-assets
```

If you see “Web UI static assets are up to date”, you’re done with the check.
If it reports an old file, the check leaves it untouched and exits with code 1.

**To update the generated files**, rebuild the bundle, then check your changes.

```sh
auto-mate run web:bundle
auto-mate run validate:web-assets
git diff --stat
```

## Try another task

Pass extra arguments after `--`. Only the requested task receives them.
For example, read a summary of the local factory ledger as JSON.

```sh
auto-mate run factory:health -- --storage local --json
```

## Can I move a workflow?

Run `auto-mate migration` to find tasks blocked by their own settings or
a prerequisite. The [factory migration guide](migration.md) shows how to
compare real checks and ledger reports before changing an entry point.

## What can I run?

| Command | Scope |
| --- | --- |
| `inspect [DIRECTORY]` | Looks for top-level build files for sbt, Zig, MoonBit and Node.js. |
| `tasks [DIRECTORY]` | Lists static task declarations from one project file. |
| `migration [DIRECTORY]` | Checks declared task graphs and local paths without running any task. |
| `plan TASK [DIRECTORY]` | Shows prerequisites, ordering and any steps that require mise’s task runner. |
| `run TASK [DIRECTORY]` | Runs selected steps once, in order, using `mise exec` for the project environment. |

Use one of `.config/mise/config.toml`, `mise.toml` or `.mise.toml`.
The planner reads literal task names and dependency lists. It cannot see
commands inside scripts, file tasks or the full set of inherited mise settings.
Resolve conflicting project files or local task overrides with mise.

### Which commands can I run?

The runner recognizes these literal commands, ordered lists of them and
dependency groups. Pass extra arguments only to a single command.

| Command form | What it runs |
| --- | --- |
| `moonx scripts/NAME.mbtx` | A project script with optional literal arguments |
| `moon run -q apps/NAME` | A MoonBit application with optional literal arguments |
| `openspec validate --all --strict` | Strict validation of the project's changes and specifications |
| `moon test tests/NAME --deny-warn --target BACKEND` | A test directory on `js`, `native`, `wasm` or `wasm-gc` |

**Preview only?** Shell expressions, task-specific tools and most environment
settings still require `mise run TASK`. The runner accepts one task setting,
`OPENSPEC_TELEMETRY = "0"`, on hosts with an executable `/usr/bin/env`.
If any selected step needs unsupported features, auto-mate stops before
starting the first step.

A failed command stops the run and returns its exit code. There’s no automatic
retry. Nested `auto-mate run` calls are blocked to prevent forwarding loops.
