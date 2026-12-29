# Inspect a project with mc-factory

You’ve just cloned a project. Which build tools might you need?
Start by looking for familiar files in its top-level directory.

## Try the factory on itself

Install JDK 25 and sbt 2.1.2. From a trusted copy of
[mc-factory](https://github.com/moonrockz/mc-factory), run this command.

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

Suppose you have [Mission Control](https://github.com/moonrockz/mission-control)
beside your mc-factory checkout. Stay in mc-factory and pass the other directory.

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

The output identifies possible tools. It tells you nothing about installed versions,
available tasks or whether a build will pass.
