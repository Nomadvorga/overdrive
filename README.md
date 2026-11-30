# Overdrive

Client-side performance mod for Minecraft 1.21.4 on Fabric. It needs only Fabric Loader, not Fabric API.

Current state:

- `helpers`: ZakoOpt's helper threads no longer busy-wait on every core while entities are drawn, which stalled frames for 15 to 35 ms.
- `strings`: the text form of a render layer is built once instead of every time it is asked for. Iris asks for it for every layer of every banner in view, every frame, which cost time and left megabytes of garbage per second near banners.
- `preload`: game and mod code that the last session loaded during play is loaded in the background once the title screen is up, so the first use of a hand, a villager or a menu no longer freezes a frame. Works from the second game start on.
- `packets`: a burst of packets from the server (a batch of chunks) is spread over several frames instead of stretching one frame to 10 to 50 ms.
- `noyield`: the game no longer gives its core away after every frame.
- A frame profiler: it shows where each frame's time goes, in an on-screen box and in `logs/overdrive-profile.log`, names the code behind every long frame and prints a profile of all frames every 30 seconds. `logs/overdrive-summary.log` is a short version of it, small enough to paste into a chat.

See [CONTEXT.md](CONTEXT.md) for the plan, the measurements and the status.

## Install

Download the jar from [Releases](../../releases) and put it in the `mods` folder. Every feature can be switched off in `config/overdrive.properties`.

## Build

```sh
JAVA_HOME=/path/to/jdk-25 ./gradlew build
```

Gradle must run on Java 25; the mod itself targets Java 21. The jar is written to `build/libs/`.
