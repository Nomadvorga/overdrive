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
| 2b. Spike attribution: per window, what the longest frame was spent on, plus GC pauses | Done, not yet run in a real game |
| 3. Parallel entity vertex building | Dropped: ZakoOpt already does it on 1.21.4 (see below) |
| 4. Parallel particles | Dropped: ZakoOpt already does it on 1.21.4 |
| 5. Lower update rate for far entities | Dropped: ZakoOpt has entity, player and item LOD plus animation freeze |
| 6. Spike removal (tick frames, GC pauses, whatever the log names) | Next, needs the log |
| 7. Exact FPS limiter (even frame times when an FPS cap is set; vanilla's limiter drifts and jitters) | Next, does not need the log |

Waiting on: a run of the profiler on the gaming PC. Put `build/libs/overdrive-0.1.0.jar` in `mods`, play in the worst-FPS and worst-stutter places, then read `logs/overdrive-profile.log`. The `worst frame:` part of each line names the cause of the spikes, and that decides what step 6 fixes first.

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
- Output: `build/libs/overdrive-0.1.0.jar`.
- `build` also runs the tests. `MixinApplyTest` loads the real game classes through Fabric Loader and checks that every hook is called from the game method it targets. Add a row there for each new mixin.
- Versions: Minecraft 1.21.4, Yarn 1.21.4+build.8, Fabric Loader 0.16.14, Gradle 9.8.2.

## Code layout

- `src/main/java/dev/overdrive/Overdrive.java`: client entry point.
- `config/Feature.java`: list of switchable features (key, default, conflicting mod ids).
- `config/OverdriveConfig.java`: reads and writes `config/overdrive.properties`.
- `mixin/OverdriveMixinPlugin.java`: applies a mixin only when the feature named by its sub-package (`dev.overdrive.mixin.<feature key>`) is enabled.
- `profiler/`: `FrameProfiler` (splits render-thread time into sections, 2-second windows, keeps the section split of the longest frame), `GcClock` (GC pause time), `Section`, `Snapshot` (numbers for overlay and log), `ProfileLog` (writes `logs/overdrive-profile.log`).
- `mixin/profiler/`: the measuring hooks. `mixin/overlay/`: the on-screen box.

## Profiler sections

Times are exclusive averages in ms per frame. Each log line ends with `gc=` (GC pause ms in the window) and `worst frame:` (the sections of the longest frame in ms, and the GC pause inside it).

| Section | Hooked method |
|---|---|
| tick | `MinecraftClient.tick` |
| terrainSetup | `WorldRenderer.setupTerrain`, `updateChunks` |
| terrainDraw | `WorldRenderer.renderLayer` |
| entities | `WorldRenderer.renderEntities` |
| blockEntities | `WorldRenderer.renderBlockEntities` |
| particles | `ParticleManager.renderParticles` |
| bufferDraw | `RenderLayer.draw` (upload and draw of buffered geometry) |
| hud | `InGameHud.render` |
| swap | `Window.swapBuffers` (waiting on GPU or vsync) |
| fpsLimit | `RenderSystem.limitDisplayFPS` |
| other | everything else in the frame |

## Decisions and dead ends

- No new chunk renderer: Sodium + Nvidium is already near the hardware limit.
- No render scale or upscaling: the GPU is not the bottleneck without shaders.
- OpenGL calls stay on one thread; only the CPU work before them is moved to workers.
- No parallel entity or particle building and no entity LOD: ZakoOpt already ships them for 1.21.4.
- The game cannot be run on the Mac used for development: the agent's shell has no desktop session, so `./gradlew runClient` hangs in `glfwInit` (tried 2026-11-30; no Docker or sudo either). It does get as far as "Overdrive loaded, features on: profiler, overlay", so the mod loads in a real Fabric client. All in-game measuring has to happen on the gaming PC.
- Published 2026-11-30: public repo https://github.com/Nomadvorga/overdrive (branch `master`), release `v0.1.0` carries `overdrive-0.1.0.jar`.
