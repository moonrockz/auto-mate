# Move a Mission Control workflow to auto-mate

Start with a check you already run. For example, you want to verify that
the shared factory skills in the test project still match the tools CLI.
Keep the original command available while you compare the two routes.

## Find a candidate

[Stage auto-mate](README.md) and change to the MoonBit Mission Control
checkout. You can inspect the project before trusting it to run commands.

```sh
auto-mate migration --require factory:bundle:check --require validate:factory
auto-mate plan factory:bundle:check
```

The report checks each task, its selected prerequisites and the paths to
their scripts or apps. A `wait_for` entry only affects order if both tasks
are selected. No tool or task runs during this inspection.

- **Candidate** means auto-mate can prepare the declared commands. You
  still need to check tool availability, required arguments, nested scripts,
  permissions, exit codes and outputs.
- **Blocked** means the plan has a problem or needs a feature the local
  runner cannot handle. Look for the prerequisite named after `via`.
- **Guard a migration** by repeating `--require TASK` for each entry point
  you rely on. A missing or blocked requirement exits 1. An inventory alone
  can succeed with blocked tasks. An unreadable configuration fails either way.

Keep mise installed. Auto-mate uses `mise exec` for the project environment
and delegates the live task listing to `mise tasks`. A script such as
`ci-local.mbtx` can also call `mise run` internally. The report checks
declarations and paths. It cannot inspect script bodies or determine
whether a release is safe to publish.

## Compare the skills check

In a trusted checkout with the pinned tools installed, run both commands.

```sh
mise run factory:bundle:check
auto-mate run factory:bundle:check
```

Look for `factory snapshot: OK` from both. This checks the repository’s
**fixture**. Installing skills in another project is a separate operation.

For a repeatable trial, return to the auto-mate checkout. Use Bash, Git,
Python 3 and a trusted local Mission Control clone containing the tested
revision. The script builds and runs project code in a temporary clone,
removes its Git remote and uses a disposable local ledger.

```sh
tests/mission-control.sh ../mission-control a015fac2f6c16783c28228e313d78d1080a57e0c
```

The trial compares the tasks and test totals for the full `validate` group.
It also tries an invalid specification, a missing draft and edits to a skill
and a schema. It checks the failure statuses and compares the ledger and
convergence reports byte for byte.
Supply another trusted revision to check for regressions before switching.

## What the factory already does

Use [Mission Control’s factory map](https://github.com/moonrockz/mission-control/blob/a015fac2f6c16783c28228e313d78d1080a57e0c/SOFTWARE_FACTORY.md)
as the inventory. The table covers the MoonBit checkout at that revision.
**Compared** applies only to the behavior named in each row. Mission Control
still implements the tools and checks behind the commands.

On macOS, **all 107 tasks passed the static checks**. The report tells
you which commands auto-mate can prepare. It cannot tell you whether
those commands work on your machine.

Try the full validation group in a trusted Mission Control checkout.

```sh
auto-mate migration --require validate
auto-mate plan validate
auto-mate run validate
```

Both runners executed 14 commands across 12 tasks. Each passed 163 OpenSpec
items and 22 JavaScript acceptance tests. When one specification was
invalid, both stopped `validate:openspec` before the acceptance tests and
returned exit code 1. Auto-mate runs steps sequentially. Mise can run
independent steps concurrently.

**Environment and tools.** The OpenSpec task sets `OPENSPEC_TELEMETRY=0`
for both commands. Auto-mate applies it through `/usr/bin/env` after mise
loads the project environment. It sets `MISE_ACTIVATE_AGGRESSIVE=1` for
those processes and tasks with tool versions to put the requested tools first. If
`/usr/bin/env` is unavailable, continue using `mise run validate`.

### What cleared the last 12 blockers?

The trial checks that all 12 entry points remain candidates. Here’s what
it actually runs in the temporary checkout.

| Declarations | What the trial checks |
| --- | --- |
| Eight tasks request their own tools | Both runners pass `lint:yaml` and build byte-identical Wasm with `rego:engine`. Six more tasks use these settings for browsers, Rego SDKs, guest kits, Scala and tutorials. |
| `list-tasks` | The live task listings match byte for byte. |
| `rdf:tests:sync` | Invalid arguments return 2. Both runners still check the embedded RDF files. The trial never requests new upstream data. |
| `build:glibc` and `test:native-zig` | Both Zig wrappers reach the intended script and return 2 for invalid arguments. Check your toolchain before a full build. |

For example, preview the tools and try the linter before switching a hook.

```sh
auto-mate plan lint:yaml
auto-mate run lint:yaml
```

Look for `YAML lint complete`. If the tool versions are missing, check
your mise installation before retrying.

### Local checks and shared files

| Workflow | Current route and evidence | Before changing the default |
| --- | --- | --- |
| Check embedded assets and build the web UI | **Compared** stale and current SVG checks, regeneration and byte-identical bundle, icon, SVG and CSS outputs. | Compare the host preview and standalone plan. Prove one invocation, failure propagation and rollback through a real forwarder. |
| Run baseline checks and trial drafts | **Compared** `validate:factory` and a missing draft. A separate `checks -- draft no-timing-gates` trial reported the same five findings and exit 1 with both runners. | Keep draft findings separate from the baseline. Preserve review for promotion, replacement and rollback. |
| Install skills, agent wrappers and profiles | **Compared** clean and edited `factory:bundle:check` fixtures. Keep `mission-control-tools factory install` for consumers. | Compare fresh installs, upgrades, edited files, lock drift and custom profiles. Preserve project-owned local rules. |
| Check OpenSpec schemas | **Compared** both `openspec:check` commands and first-schema failure. Keep setup and upgrades under the existing process. | Verify install and upgrade behavior separately. Keep OpenSpec optional for other projects. |

### Evidence and storage

| Workflow | Current route and evidence | Before changing the default |
| --- | --- | --- |
| Track situations, reviews and evidence | **Compared** opening a local change with mise, recording evidence through auto-mate and reading identical brief, summary and health JSON. | Test findings, retry limits, exceptions and replay. Keep the existing event log and its storage adapters. |
| Check convergence | **Compared** `factory -- converge --base HEAD~1 --json` on one commit. | Exercise exceeded budgets and differing base revisions. The delivery manager still decides how to proceed. |
| Synchronize or migrate storage | Keep branch, journal, in-tree, sync and migration operations with [the tools CLI](https://github.com/moonrockz/mission-control/tree/a015fac2f6c16783c28228e313d78d1080a57e0c/apps/tools). | Prove idempotence, recovery, native journal support and authority to write before redirecting shared state. |
| Share standards and track ports | Keep standards sources, locks, package verification and `port status` / `port check` with the tools CLI. | Compare offline installs, drift detection and source revision checks in a consumer project. |

### Project rules and delivery

| Workflow | Current route and evidence | Before changing the default |
| --- | --- | --- |
| Guide people and agents | Keep the dictionary, KB, skills, language profiles, local rules, reviews, performance and UX audits, documentation scoring and feedback in Mission Control. | Map command roles in each profile. Preserve independent reviews, evidence and named decision makers. |
| Plan and land work | Keep journey milestones, work tracking, standard and campaign flows, spikes, verification modes, hooks and landing checks in Mission Control. | Compare required coverage and failure behavior for each gate before changing hooks or branch rules. |
| Build, lint and test | **Compared** the full `validate` group on macOS. Tool requests are visible in each plan. | Verify native, Wasm, Wasm GC and JS independently. Preserve browser engines, launch, smoke, property and acceptance coverage. |
| Run CI and measure delivery | Keep local CI levels, scope selection, pass records, metrics, runner budgets and `ci-ok` with the existing workflows. | Compare selected jobs, skipped work, trust and stale results on the same revision. |
| Package and release | Keep versioning, site and binary builds, channel manifests, signatures, provenance, smoke checks, waivers and publication on the existing routes. | Compare dry runs by platform. Retain manual Stable promotion and verify artifact identity before any real switch. |

## Switch one entry point

1. Record the revision, tool versions, inputs and expected writes. Compare
   both success and failure in isolated copies for any task that writes files.
2. Switch one caller after the comparison passes. Keep the original
   implementation available for rollback. A mise task that simply calls
   back into its own imported definition would form a loop.
3. If the new route fails, stop. Restore the previous route explicitly
   before the next attempt. Avoid automatic retries of a task that may
   already have changed files or published an artifact.

The [suite coverage register](https://github.com/moonrockz/mission-control-suite/blob/main/kb/factory-coverage.md)
tracks wider design goals. Repeat these checks for each implementation.
The MoonBit results do not establish Scala or Blood parity.
