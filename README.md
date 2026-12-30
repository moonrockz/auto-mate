# <img src="docs/assets/auto-mate.png" alt="The Moonrockz rabbit and its robot teammate high-five" width="80" align="middle"> auto-mate

**auto-mate** is an automation tool in the [Mission Control Suite](https://github.com/moonrockz/mission-control-suite).
You can use it locally without a Mission Control installation, server or account.

**First working command.** `inspect` reports recognizable build files in one directory.
You can try it on this repository or point it at a project written in another language.

## Try it

With JDK 25 and sbt 2.1.2, run this command from a trusted checkout.

```sh
sbt "run inspect ."
```

Look for `build.sbt (sbt)` in the output. To check another project, replace the dot
with its directory. See [Getting Started](https://moonrockz.github.io/auto-mate/) for examples and limits.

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

Our first planned use of auto-mate is a software factory. Once you know which
build tools a project uses, the next question is which tasks you can run and
what they depend on. Task execution, verification reuse and release promotion
are still design work.
See the suite's [factory design](https://github.com/moonrockz/mission-control-suite/blob/main/kb/designs/factory.md)
and [roadmap](https://github.com/moonrockz/mission-control-suite/blob/main/kb/factory-roadmap.md).

Keep the library usable independently of the CLI. Put project conventions and CI
provider details at the edges so another team can use its own tools and policies.
