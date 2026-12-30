# Getting started with auto-mate

![The Moonrockz rabbit taps a phone to bring its robot teammate to life](assets/mobile-activation.png)
You’ve just cloned a project. Which build tools might you need?
Start by looking for familiar files in its top-level directory.

## Try the factory on itself

Install JDK 25 and sbt 2.1.2. The repository and CLI still use the name
[`mc-factory`](https://github.com/moonrockz/mc-factory). From a trusted
checkout, run this command.

```sh
sbt "run inspect ."
```

Among the sbt messages, look for this line.

```text
build.sbt (sbt)
```

The dot means the current directory. Running sbt builds the factory itself.
The inspector checks filenames without reading build scripts or executing tasks.

## Check a different project

![The Moonrockz rabbit and its robot teammate share a keyboard](assets/pair-programming.png)
Suppose you have [Mission Control](https://github.com/moonrockz/mission-control)
beside your auto-mate checkout. Stay in the same folder and pass the other directory.

```sh
sbt "run inspect ../mission-control"
```

You should see two files that point to MoonBit.

```text
moon.mod (MoonBit)
moon.work (MoonBit)
```

You can run this inspection without installing MoonBit.

## Understand the result

| File | Possible tool or ecosystem |
| --- | --- |
| `build.sbt` | sbt |
| `build.zig` | Zig |
| `moon.mod`, `moon.mod.json`, `moon.work` | MoonBit |
| `package.json` | Node.js |

**No recognized files?** Check that you chose the project directory. The inspector
skips nested folders and symbolic links to files. In a monorepo, try the package
directory directly.

**Cannot inspect the directory?** Check the path and your read permissions.
A missing or unreadable directory makes the command fail.

## What comes after inspection?

The files give you a starting point. Check the project's own build guide
for the versions to install and the commands to run.

We plan to let you trace a build from the output you want back to the tasks
it needs. Explore the [software factory roadmap](https://github.com/moonrockz/mission-control-suite/blob/main/kb/factory-roadmap.md)
to see where that work fits.
