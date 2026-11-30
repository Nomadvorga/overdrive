# Overdrive: project context

Last updated: 2026-11-30

## What this is

Overdrive is a client-side performance mod for Minecraft 1.21.4 on Fabric (OpenGL).

Goal: about +50% FPS in heavy scenes (many mobs, items, chests, particles) and steadier frame times everywhere, without visible quality loss and without breaking other mods. "+50% in every case" is not promised: in an empty field the remaining cost is not something a mod can remove.

Why this direction: on the target PC (i5-12400F, RTX 3060, no shaders, Sodium + Nvidium and about 15 other optimization mods) terrain is already cheap and the GPU is mostly idle. The limit is the single render thread, which still does entities, block entities, particles and the client tick while the other CPU threads sit idle. The first plan was to move that work onto worker threads; ZakoOpt, which is installed there, turned out to do that already, so Overdrive now goes after frame-time spikes instead (see Status).

## Rules the mod follows

- Every optimization is a separate feature with an on/off line in `config/overdrive.properties`.
- A feature that is off, or that conflicts with an installed mod, is not applied at all.
- A hook that fails to attach never crashes the game (`required: false`, `defaultRequire: 0`).
- Depends only on Fabric Loader, not Fabric API.

## Status

| Step | State |
|---|---|
| 1. Project skeleton that compiles | Done |
| 2. Frame profiler (overlay + log file) | Done, not yet run in a real game |
| 2b. Spike attribution: per window, what the longest frame was spent on, plus GC pauses | Done, ran on the gaming PC (0.1.0) |
| 2c. Finer attribution (0.1.1): sections packets, hand, screen, blit, events; slowest entity of the longest frame; GC collector and JVM arguments in the log header; on-screen warning when a pausing collector freezes the game | Done, ran on the gaming PC (0.1.1) |
| 2d. Spike sampler (0.2.0): a second thread records the section and call stack of the render thread while a frame runs long; frames of 15 ms or more get a `spike` block in the log | Done, not yet run in a real game |
| 3. Parallel entity vertex building | Dropped: ZakoOpt already does it on 1.21.4 (see below) |
| 4. Parallel particles | Dropped: ZakoOpt already does it on 1.21.4 |
| 5. Lower update rate for far entities | Dropped: ZakoOpt has entity, player and item LOD plus animation freeze |
| 6. Spike removal for the hitches left after ZGC (see "Second log") | Next, needs a 0.2.0 log with `spike` blocks |
| 7. Exact FPS limiter (even frame times when an FPS cap is set; vanilla's limiter drifts and jitters) | Next, does not need the log |

Waiting on: a third log from the gaming PC, taken with 0.2.0. Minecraft's own classes show up in it under intermediary names (`class_761.method_22710`); translate them with the Yarn mappings before reading.

## First log (2026-11-30, 0.1.0, Windows 11, Java 25.0.1, 8 GB heap, uncapped FPS)

- Average FPS is 300 to 900 (frames of 1 to 3 ms). Average FPS is not the problem; spikes are.
- GC pauses are the main spike: in 24 of 32 two-second windows the longest frame held a GC pause, in 17 the pause was most of that frame. Pauses 6 to 61 ms, one 181 ms, 1.5 s in total over 64 s. That is the default G1 collector. Fix is a setting, not code: JVM argument `-XX:+UseZGC`. Capping FPS also cuts the garbage rate.
- Other spikes, to be explained by the 0.1.1 log: entities 43, 74 and 167 ms while the entity count rose from 74 to 118; "other" 144 ms plus terrainSetup 49 ms on arriving in a new area; swap 93 ms; tick 27 ms; "other" 10 to 27 ms.
- "other" was about half of every frame, which is why 0.1.1 splits it up.
- 10 FPS with `fpsLimit` at 97 ms is Minecraft's limit for an unfocused window, not a problem.

## Second log (2026-11-30, 0.1.1, ZGC on, uncapped FPS)

- GC spikes are gone: `gc=0ms` in all 70 windows.
- Steady play is smooth: 700 to 1900 FPS with a longest frame of 2 to 7 ms; 250 to 330 FPS with 150 to 210 entities in a lobby, longest frame 6 to 21 ms, entities and "other" about 35% each.
- What is left are hitches at transitions:
  - first frame after each server or world change (8 times): 43 to 120 ms, terrainSetup 23 to 61 ms plus "other" 20 to 30 ms (the `fpsLimit` 15 ms in those frames is the 60 FPS menu cap ending);
  - the world change itself: packets 34 and 93 ms;
  - first seconds after joining while chunks load: "other" 16 to 43 ms, terrainSetup 36 ms;
  - clicking in menus or opening a screen: events 24 to 107 ms, once tick 61 ms plus screen 13 ms;
  - arriving in the crowded lobby: tick 34 ms, "other" 18 ms, entities 13 ms (one player 5.3 ms);
  - small ones: particles 7 to 12 ms, terrainSetup 9 to 14 ms.
- Section names cannot say which code or mod is behind "other", packets or tick, hence the spike sampler in 0.2.0.
- He plays on servers with lobby hopping (Noxesium is installed), so world changes are frequent.

## What ZakoOpt already covers (read 2026-11-30, commit 19c861f)

ZakoOpt (https://github.com/3ako/ZakoOpt, LGPL-3.0) is installed on the target PC. On 1.21.4 it already has:

- `parallel_models`: hooks `Model.render`, snapshots the posed parts on the render thread, reserves the vertices in the buffer and lets workers write them. Off under Iris shaders and below 4 CPU threads.
- `parallel_particles`, `entity_lod`, `player_lod`, `item_lod`, entity animation freeze, baked chests and signs, fewer allocations.

A second mod hooking the same methods and buffers would fight it, so Overdrive does not redo any of this. ZakoOpt has nothing for frame-time spikes (tick frames, GC pauses, hitches), which is where Overdrive works now.

## How to build and test

```sh
JAVA_HOME=~/.jdks/jdk-25.0.5.1+2/Contents/Home ./gradlew build --console=plain
```

- Gradle must run on Java 25 (Loom 1.19.6 requires it). The mod itself is compiled for Java 21.
- Output: `build/libs/overdrive-<version>.jar`; the version is `mod_version` in `gradle.properties`.
- `build` also runs the tests. `MixinApplyTest` loads the real game classes through Fabric Loader and checks that every hook is called from the game method it targets. Add a row there for each new mixin.
- Versions: Minecraft 1.21.4, Yarn 1.21.4+build.8, Fabric Loader 0.16.14, Gradle 9.8.2.

## Code layout

- `src/main/java/dev/overdrive/Overdrive.java`: client entry point.
- `config/Feature.java`: list of switchable features (key, default, conflicting mod ids).
- `config/OverdriveConfig.java`: reads and writes `config/overdrive.properties`.
- `mixin/OverdriveMixinPlugin.java`: applies a mixin only when the feature named by its sub-package (`dev.overdrive.mixin.<feature key>`) is enabled.
- `profiler/`: `FrameProfiler` (splits render-thread time into sections, 2-second windows, keeps the section split of the longest frame), `GcClock` (GC pause time), `SpikeSampler` (call stacks of long frames), `Section`, `Snapshot` (numbers for overlay and log), `ProfileLog` (writes `logs/overdrive-profile.log`).
- `mixin/profiler/`: the measuring hooks. `mixin/overlay/`: the on-screen box.

## Profiler sections

Times are exclusive averages in ms per frame. Each log line ends with `gc=` (GC pause ms in the window) and `worst frame:` (the sections of the longest frame in ms, the GC pause inside it, and the entity that took longest to draw in it when that is 1 ms or more).

Every frame of 15 ms or more (not counting the FPS limiter) is followed by a `spike` block: the frame's sections, then up to four lines of `count x section: innermost call < caller < ...` (ten calls deep), taken every 2 ms from the 8th ms of the frame on.

| Section | Hooked method |
|---|---|
| tick | `MinecraftClient.tick` |
| packets | the `runTasks()` call in `MinecraftClient.render` (server packets and other queued work) |
| terrainSetup | `WorldRenderer.setupTerrain`, `updateChunks` |
| terrainDraw | `WorldRenderer.renderLayer` |
| entities | `WorldRenderer.renderEntities` |
| blockEntities | `WorldRenderer.renderBlockEntities` |
| particles | `ParticleManager.renderParticles` |
| bufferDraw | `RenderLayer.draw` (upload and draw of buffered geometry) |
| hand | `GameRenderer.renderHand` |
| hud | `InGameHud.render` |
| screen | the `Screen.renderWithTooltip` call in `GameRenderer.render` (inventory, chat and other screens) |
| blit | the `Framebuffer.draw` call in `MinecraftClient.render` |
| swap | `Window.swapBuffers` (waiting on GPU or vsync) |
| events | `RenderSystem.pollEvents` (window and input events, runs inside swap) |
| fpsLimit | the `RenderSystem.limitDisplayFPS` call in `MinecraftClient.render` |
| other | everything else in the frame |

## Decisions and dead ends

- No new chunk renderer: Sodium + Nvidium is already near the hardware limit.
- No render scale or upscaling: the GPU is not the bottleneck without shaders.
- OpenGL calls stay on one thread; only the CPU work before them is moved to workers.
- No parallel entity or particle building and no entity LOD: ZakoOpt already ships them for 1.21.4.
- The game cannot be run on the Mac used for development: the agent's shell has no desktop session, so `./gradlew runClient` hangs in `glfwInit` (tried 2026-11-30; no Docker or sudo either). It does get as far as "Overdrive loaded, features on: profiler, overlay", so the mod loads in a real Fabric client. All in-game measuring has to happen on the gaming PC.
- Published 2026-11-30: public repo https://github.com/Nomadvorga/overdrive (branch `master`), each version is a release there with its jar (`v0.1.0`, `v0.1.1`, `v0.2.0`).
