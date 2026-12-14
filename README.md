# Stillwater

A client-side Fabric mod that works out the Minecraft world seed from animal spawns and bedrock.

Join an Overworld and play as usual. Stillwater starts looking as soon as nearby animals and chunks load. When it finds a match, click the seed in chat to copy it. Click **Details** and press Enter to see which animals helped.

## Install

Use Minecraft Java **26.4**, Fabric Loader **0.20.1** or newer, and Java **25**.

1. Download the Stillwater JAR from [Releases](https://github.com/dufve/Stillwater/releases/latest) or build it below.
2. Remove any older Stillwater JARs from your `mods` folder.
3. Put the new JAR in `mods` and launch Fabric.

Fabric API is optional. Nothing needs to be installed on the server. Check the server rules before using Stillwater in multiplayer.

## Commands

Type `/stillwater` for help or press Tab to complete a command. Clicking a command fills in the chat box. Press Enter to run it.

| Command | What it does |
| --- | --- |
| `/stillwater status` | Show what's loaded and whether the search is running. |
| `/stillwater seed` | Show the last verified seed again. |
| `/stillwater why` | Show the winning group and the number of blocks checked. |
| `/stillwater animals [page]` | List animals. Hover over a row for coordinates and rotation. |
| `/stillwater packs [page]` | See possible groups during the search and predicted spawns afterward. |
| `/stillwater chunks` | Show deep block palettes and delivery history for the current chunk. |
| `/stillwater stop` | Pause recording and cancel the search. |
| `/stillwater retry` | Reuse recorded animals and read the bedrock again. |
| `/stillwater log quiet` | Show results and errors only. |
| `/stillwater log normal` | Show occasional progress and the result. This is the default. |
| `/stillwater log debug` | Show the search steps in chat. |

Logging preferences and observations reset when you reconnect or respawn. The seed and chunk coordinates can appear in `logs/latest.log`. Check the file before sharing it.

## If the search stalls

Try an area with animals that haven't had much time to wander. Three or four animals from the same spawn group usually give a faster result than a pair. Stillwater tries again when more animals appear.

The client receives the position and rotation the server last tracked. An animal may have moved before you saw it. A chunk you receive for the first time may also have been generated months ago. Stillwater looks for the [palette changes left by a disk reload](docs/generation.md#chunk-history). A generation pattern can persist as long as a chunk stays in memory. Neither pattern gives a generation date.

The search assumes vanilla Overworld generation. Altered bedrock, hidden blocks or custom spawn tables can prevent a match. See [How it works](docs/generation.md) for the assumptions behind the search. [The math behind Stillwater](docs/math.md) follows one seed from the first animal positions through the final bedrock check.

## Build

Install a JDK 25 and Python 3.10 or newer. Check that `java`, `javac` and `jar` are on your PATH.

```sh
python3 build.py --test
```

On Windows use `py -3 build.py --test`. Skip `--test` for a build only. The first build downloads the compiler dependencies listed in `dependencies.json` and checks their SHA-256 hashes. Later builds can run offline. The mod is written to `build/Stillwater-0.6.0.jar`.

The tests cover palette order, movement masks, command completion, spawn tables, pack matching, 16 redraw schedules and four recorded worlds. They run the [worked example](docs/Trace.java) in the math guide. They also check that the solver rejects a mismatched block sample. They don't launch Minecraft.

## Publishing a release

Push the tested commit to main, then push a version tag matching `src/main/resources/fabric.mod.json`. For version 0.6.0 the commands are `git tag v0.6.0` and `git push origin v0.6.0`. The tag workflow runs the tests and publishes the resulting JAR on GitHub Releases. Ordinary branch pushes only produce build artifacts.
