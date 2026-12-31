# <img src="docs/assets/auto-mate.png" alt="The Moonrockz rabbit and its robot teammate high-five" width="80" align="middle"> auto-mate

**auto-mate** is an automation tool in the [Mission Control Suite](https://github.com/moonrockz/mission-control-suite).
You can use it locally without a Mission Control installation, server or account.

## Try it

Use JDK 25 and sbt 2.1.2 in a trusted auto-mate checkout. On macOS or Linux,
stage the CLI once and add it to your current shell.

```sh
sbt stage
export PATH="$PWD/target/auto-mate:$PATH"
auto-mate inspect .
```

Look for `build.sbt (sbt)`. You can also use
`java -jar target/auto-mate/auto-mate.jar inspect .` on any platform.

If [Mission Control](https://github.com/moonrockz/mission-control) is next
door, preview its web asset check without installing MoonBit or starting mise.

```sh
auto-mate tasks ../mission-control
auto-mate plan validate:web-assets ../mission-control
```

Ready to run it? In a **trusted** checkout with its mise tools installed,
`auto-mate run validate:web-assets ../mission-control` checks for stale assets.
See [Getting Started](docs/README.md) for the repair step and supported tasks.
[Compose existing tasks in Scala](docs/composition.md) to run lint and validation
together with `auto-mate run verify`.
Use the [factory migration guide](docs/migration.md) to see which checks
have been compared and which responsibilities stay with Mission Control.
The [published guide](https://moonrockz.github.io/auto-mate/) follows main.

If you cloned the former `mc-factory` repository, update the remote in your existing checkout.

```sh
git remote set-url origin https://github.com/moonrockz/auto-mate.git
```

## Contribute

```sh
sbt test
sbt laikaSite
```

Open `target/docs/site/index.html` to read the site locally. The first build downloads
dependencies. No deployment credentials are needed. For illustrations and
icons, see the [brand guide](brand/README.md).

## Direction

The first software factory workflow reads a project's mise task declarations
and runs supported MoonBit commands locally. Verification reuse and release
promotion are still design work.
See the suite's [factory design](https://github.com/moonrockz/mission-control-suite/blob/main/kb/designs/factory.md)
and [roadmap](https://github.com/moonrockz/mission-control-suite/blob/main/kb/factory-roadmap.md).

Keep the library usable independently of the CLI. Put project conventions and CI
provider details at the edges so another team can use its own tools and policies.
