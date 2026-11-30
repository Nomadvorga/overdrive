# Overdrive

Client-side performance mod for Minecraft 1.21.4 on Fabric. It needs only Fabric Loader, not Fabric API.

Current state:

- `helpers`: ZakoOpt's helper threads no longer busy-wait on every core while entities are drawn, which stalled frames for 15 to 35 ms.
- `noyield`: the game no longer gives its core away after every frame.
- A frame profiler: it shows where each frame's time goes, in an on-screen box and in `logs/overdrive-profile.log`, names the code behind every long frame and prints a profile of all frames every 30 seconds.

See [CONTEXT.md](CONTEXT.md) for the plan, the measurements and the status.

## Install

Download the jar from [Releases](../../releases) and put it in the `mods` folder. Every feature can be switched off in `config/overdrive.properties`.

## Build

```sh
JAVA_HOME=/path/to/jdk-25 ./gradlew build
```

Gradle must run on Java 25; the mod itself targets Java 21. The jar is written to `build/libs/`.
