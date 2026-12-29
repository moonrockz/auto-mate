# <img src="docs/assets/mc-factory.png" alt="" width="64" align="middle"> mc-factory

A general-purpose software factory in the [Mission Control Suite](https://github.com/moonrockz/mission-control-suite).
Use it from a local checkout without a Mission Control installation, server or account.

**First working command.** `inspect` reports recognizable build files in one directory.
You can try it on this repository or point it at a project written in another language.

## Try it

With JDK 25 and sbt 2.1.2, run these commands from a trusted checkout of mc-factory.

```sh
sbt "run inspect ."
```

Look for `build.sbt (sbt)` in the output. To check another project, replace the dot
with its directory. [See the inspection guide](docs/README.md) for examples and limits.

## Contribute

```sh
sbt test
sbt laikaSite
```

Open `target/docs/site/index.html` to read the site locally. The first build downloads
dependencies. No deployment credentials are needed.

## Direction

The next question is which tasks a contributor can run and what those tasks depend on.
Task execution, verification reuse and release promotion are still design work.
See the suite's [factory design](https://github.com/moonrockz/mission-control-suite/blob/main/kb/designs/factory.md)
and [roadmap](https://github.com/moonrockz/mission-control-suite/blob/main/kb/factory-roadmap.md).

Keep the library usable independently of the CLI. Put project conventions and CI
provider details at the edges so another team can use its own tools and policies.
