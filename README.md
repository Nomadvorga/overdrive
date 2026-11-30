# Overdrive

Client-side performance mod for Minecraft 1.21.4 on Fabric. It needs only Fabric Loader, not Fabric API.

Current state (0.1.0): a frame profiler. It shows where each frame's time goes and what the longest frame was spent on, in an on-screen box and in `logs/overdrive-profile.log`. The optimizations built on those numbers come next; see [CONTEXT.md](CONTEXT.md) for the plan and status.

## Install

Download the jar from [Releases](../../releases) and put it in the `mods` folder. Every feature can be switched off in `config/overdrive.properties`.

## Build

```sh
JAVA_HOME=/path/to/jdk-25 ./gradlew build
```

Gradle must run on Java 25; the mod itself targets Java 21. The jar is written to `build/libs/`.
