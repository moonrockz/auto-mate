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

## How can I combine checks?

[Define a local verification group](composition.md) in `automate.scala`.
Preview it with `auto-mate plan verify` before running lint and validation
together. If a Scala file is present, its name appears alongside the mise
file in the plan.

## Can I move a workflow?

Run `auto-mate migration` to find tasks blocked by their own settings or
a prerequisite. The [factory migration guide](migration.md) shows how to
compare real checks and ledger reports before changing an entry point.

## What can I run?

| Command | Scope |
| --- | --- |
| `inspect [DIRECTORY]` | Looks for top-level build files for auto-mate, sbt, Zig, MoonBit and Node.js. |
| `tasks [DIRECTORY]` | Lists mise tasks and any Scala groups or overrides. |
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
| `moonx moonrockz/zig-cross@VERSION exec TARGET -- moonx scripts/NAME.mbtx` | A project script under Zig for `host` or `linux-x64` |

A standalone `mise tasks` declaration such as `list-tasks` runs mise’s own
listing. It accepts no extra arguments. Use `auto-mate tasks` to inspect
declarations without starting mise.

### What else will run?

**Check the tools.** Try `auto-mate plan lint:yaml` in Mission Control.
These versions apply to this task alone.

```text
lint:yaml  moonx scripts/lint-yaml.mbtx
  tool uv@0.13.10
  tool yamllint@1.38.0
Selected: 1. Executed: 0.
```

**Look for follow-up work.** Run `auto-mate plan rdf:tests:sync` to see
why a failed sync can still update a file. Mise declares
`rdf:tests:embed` as a follow-up using `depends_post`. Auto-mate checks
both scripts before starting. It runs the follow-up even after a nonzero
exit and returns the first failure code. Only the sync gets your arguments.

### When should I keep using mise?

Use `mise run` for shell expressions,
templates, floating tool requests like `latest`, and nested or multiple
follow-ups. Auto-mate supports one follow-up between two tasks without
other dependencies or ordering rules.

For tool versions, use literal numbers such as `0.13.10` or a vendor
version like `microsoft-25.0.5.1`. The runner recognizes plain tool names,
unscoped npm packages and GitHub releases with an optional `version_prefix`.
The only supported task environment override is `OPENSPEC_TELEMETRY = "0"`
on hosts with an executable `/usr/bin/env`.

Unsupported steps stop the plan before the first command starts. A failed
command stops its sequence. Auto-mate never retries automatically and
blocks nested `auto-mate run` calls to prevent forwarding loops.
