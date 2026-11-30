# Overdrive: project context

Last updated: 2026-11-30

## What this is

Overdrive is a client-side performance mod for Minecraft 1.21.4 on Fabric (OpenGL). Current version: 0.2.0.

Goal: no lag spikes and steady frame times, without visible quality loss and without breaking other mods. The owner also asked for "+50% FPS in any case"; that is not promised and, as the logs show, not the problem: the game already runs at 250 to 1900 FPS, and what is felt are single long frames.

How it got here: the first plan was to move entity, particle and tick work from the single render thread onto idle CPU threads. ZakoOpt, which is installed on the target PC, turned out to do that already. So Overdrive became a measuring tool first (profiler, then spike sampler) and fixes only what the measurements name. So far the measurements removed the biggest spike source with a setting (ZGC) instead of code.

## Where things stand (read this first)

1. Done: profiler and spike sampler, and since 0.3.0 the first two optimizations, `priority` and `noyield` (see "Optimizations"). Neither has run on the target PC yet.
2. Done on the target PC: ZGC is on, GC pauses are gone.
3. Fourth log (0.2.1, see "Fourth log") shows the main repeating hitch: 20 to 55 ms stalls inside the entity pass during which the render thread could not be sampled. Prime suspect: ZakoOpt's "Multithreaded models" helpers, which busy-wait. Not proven.
4. The owner asked (2026-11-30) for "very very" CPU and GPU optimization, +50% FPS everywhere, and does not want more measuring rounds. Told him again: not attainable everywhere on top of his mod set (steady play is already 430 to 520 FPS with no hot spot except unattributed "other", about 40%); the big loss is the entity-pass stalls, which is where +50% and more is possible.
   Waiting on the owner: a 0.3.0 log. It answers three things at once: whether `priority` + `noyield` removed the stalls (`stalled` lines, entity spikes), whether ZakoOpt's helpers are the runnable threads, and what "other" consists of (`profile` blocks). He pastes logs into chat and they get cut at roughly 60 to 80 KB; ask for the file itself.
   Next after that: if stalls remain, cap or park ZakoOpt's helpers (a mixin into `zako.opt.particle.Workers`, or an upstream issue); then optimize the biggest items of the `profile` block; then the one-off hitches (world entry, first chat open).
5. Can be done any time without a log: the exact FPS limiter (step 7), useful once the owner caps FPS.

## Target PC and its settings

- i5-12400F (12 threads), RTX 3060, Windows 11, Java 25.0.1, 8 GB heap, plays without shaders, FPS uncapped so far (advised: cap at the monitor's refresh rate or 240).
- About 100 mods, among them Sodium 0.6.13, Nvidium, Iris, ZakoOpt 1.1.6, Lithium, ModernFix, FerriteCore, ImmediatelyFast, Exordium, Enhanced Block Entities, EntityCulling, More Culling, DashLoader, Flashback, LambDynamicLights, 3D Skin Layers, Wavey Capes, Noxesium, Fabric Loader 0.20.1. The full list is in the header of every profile log.
- JVM arguments field in the launcher, as of 2026-11-30: `-Duser.language=en -XX:+UseZGC -XX:+AlwaysPreTouch --add-modules jdk.incubator.vector`. The launcher itself appends `-Xms512m -Xmx8128m` and a few diagnostic options.
- Before that the field held a full G1 tuning set. Adding `-XX:+UseZGC` next to `-XX:+UseG1GC` stops the JVM with "Multiple garbage collectors selected", so always hand over the whole argument line, never "add this flag".

## How the work is done

- Small steps, a short report after each, tests green before reporting.
- The game cannot be started on the development Mac (see "Decisions and dead ends"), so every in-game check is a run by the owner on the target PC. He takes the jar from the GitHub release and pastes `logs/overdrive-profile.log` into the chat.
- Delivery of a new version: bump `mod_version` in `gradle.properties`, build, commit, push, `gh release create v<version> build/libs/overdrive-<version>.jar`. Plain `git push` has no credentials on the Mac; use `git -c credential.helper= -c credential.helper='!gh auth git-credential' push origin master`.
- Keep this file current after every step.

## Rules the mod follows

- Every optimization is a separate feature with an on/off line in `config/overdrive.properties`.
- A feature that is off, or that conflicts with an installed mod, is not applied at all.
- A hook that fails to attach never crashes the game (`required: false`, `defaultRequire: 0`).
- Depends only on Fabric Loader, not Fabric API.

## Status

| Step | State |
|---|---|
| 1. Project skeleton that compiles | Done |
| 2. Frame profiler (overlay + log file) | Done, ran on the gaming PC (0.1.0) |
| 2b. Spike attribution: per window, what the longest frame was spent on, plus GC pauses | Done, ran on the gaming PC (0.1.0) |
| 2c. Finer attribution (0.1.1): sections packets, hand, screen, blit, events; slowest entity of the longest frame; GC collector and JVM arguments in the log header; on-screen warning when a pausing collector freezes the game | Done, ran on the gaming PC (0.1.1) |
| 2d. Spike sampler (0.2.0): a second thread records the section and call stack of the render thread while a frame runs long; frames of 15 ms or more get a `spike` block in the log | Done, ran on the gaming PC (0.2.0) |
| 2e. Sampler 0.2.1: world-entering frame sampled, spike blocks as a pruned call tree, log decoder script | Done, ran on the gaming PC (0.2.1) |
| 2f. Sampler 0.2.2: `stalled` lines (render thread out of reach, sampler late, runnable threads), every long frame reported even without samples, sampler thread at highest priority | Done, not yet run in a real game |
| 2g. Steady profile (0.3.0): one look in five (about 200 a second) goes into a call tree of all frames; a `profile` block every 30 s gives shares of the render thread's time | Done, not yet run in a real game |
| 3. Parallel entity vertex building | Dropped: ZakoOpt already does it on 1.21.4 (see below) |
| 4. Parallel particles | Dropped: ZakoOpt already does it on 1.21.4 |
| 5. Lower update rate for far entities | Dropped: ZakoOpt has entity, player and item LOD plus animation freeze |
| 6. Spike removal for the hitches left after ZGC (see "Second log", "Fourth log") | Started in 0.3.0: `priority`, `noyield`; effect not yet measured |
| 7. Exact FPS limiter (even frame times when an FPS cap is set; vanilla's limiter drifts and jitters) | Next, does not need the log |

Reading a 0.2.0 log: Minecraft's own classes appear under intermediary names (`class_761.method_22710`) because the game is not deobfuscated on the target PC. Translate them with `tools/decode-log.py` (it reads the Yarn mappings in `~/.gradle/caches/fabric-loom/1.21.4/`) before drawing conclusions. Mod classes keep their real names, and handlers merged in by other mods carry the mod id in the method name.

Notes for step 7 (exact FPS limiter): vanilla `RenderSystem.limitDisplayFPS` stores the actual wake-up time as the start of the next interval, so every oversleep adds up, and it waits with `glfwWaitEventsTimeout`, which is only millisecond-accurate on Windows. Plan: keep a deadline schedule (next = previous deadline + interval, reset when more than one interval behind), wait coarsely with `glfwWaitEventsTimeout`, then spin for the last millisecond or so. Feature key `pacing`. The profiler already measures the limiter at its call site, so replacing the method does not break the `fpsLimit` section.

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

## Third log (2026-11-30, 0.2.0, ZGC on; only 17:16:41 to 17:16:43 arrived, the paste was cut)

- It covers the first 2 seconds after the first world join of the session: 69 FPS, longest frame 316 ms ("other" 256 ms), about 35 frames of 15 to 123 ms.
- These frames are a cold start, not a steady cost: samples sit in class loading on the render thread (`KnotClassDelegate.loadClass`, mixin transform, `defineClass`, jar reads), in lambda and string-concat linking (`InnerClassLambdaMetafactory`, `StringConcatFactory`), and in trivial methods (`Float.intBitsToFloat`, `Matrix4f.scale`), which means not yet compiled code. Entities cost 8 to 15 ms for 20 entities, nearly all in `ItemEntityRenderer.renderStack` -> Sodium `BakedModelEncoder.writeQuadVertices`; whether that stays after warm-up is unknown until the rest of the log arrives.
- First tick 58 ms: `ClientWorld.randomBlockDisplayTick` -> ZakoOpt `AmbientBiomes.biome` -> `BiomeAccess.getBiome` (ZakoOpt's biome cache filling), 9 of 46 samples; 37 samples were not listed.
- terrainSetup: Nvidium uploads (`SectionManager.uploadChunkBuildResult`, sparse buffer commit), Sodium translucent sort triggers, `createRebuildTask` copying ScalableLux light arrays. "other": Sodium's console text (a Sodium message was on screen), Iris translucency ordering, ScalableLux light updates, `getEntitiesToRender`.
- Two faults of the 0.2.0 sampler showed up: the 316 ms frame had no spike block, because the frame that enters a world starts on a menu and menu frames were not sampled and grouping by the whole 10-deep stack split samples into "1x" lines and hid most under "elsewhere". Both are fixed in 0.2.1.

## Fourth log (2026-11-30, 0.2.1, 17:34:18 to 17:34:47, cut again)

- Repeating hitch, tens of times in 30 s: frames of 20 to 55 ms that are almost all `entities`, with one entity taking the whole time (chest_minecart 21 to 53 ms, sheep 30 to 33 ms). Sampling runs every 1 ms, yet these frames have 1 or 2 samples, and those often lie after the entity pass (blockEntities, swap, events). So for the length of the stall neither the render thread handed over a stack nor did the sampler get a second sample. Windows without them run at 430 to 520 FPS with a longest frame of 8 to 12 ms.
- Prime suspect (not proven): ZakoOpt `parallel_models`. In its source (`common/.../particle/Workers.java`, commit 19c861f) the pool has `min(8, cpus - 2)` threads = 8 on this 12-thread CPU; `ParallelModels.add` starts them at the 24th model of a pass, and from then until the pass ends every helper loops on `Thread.onSpinWait()` whenever it has no item. The render thread also spins in `Stream.await` / `finish` until helpers finish what they claimed. With 9 threads spinning, any thread Windows takes off a core (render thread or a helper holding an item) costs one or two 15.6 ms time slices, which fits the stall lengths. An earlier idea, that Overdrive's own sampler causes them, does not fit: a frame is only sampled after 5 ms and the single samples are not at native calls.
- 0.2.2 was made to prove or refute this: the sampler thread now has the highest priority, and a `stalled` line reports the longest wait for the render thread's stack, how late the sampler woke, and the other runnable threads by name (e.g. `8 zakoopt-worker`).
- One-off hitches seen:
  - world entry 341 ms: Sodium `RenderSectionManager.<init>` (67 of 172 samples in that one call, more under `SodiumWorldRenderer.loadLevel`), skinlayers3d building the 3D hand mesh 21 ms, Exordium creating its framebuffers 17 ms;
  - next frame 113 ms: ZakoOpt `AmbientBiomes.biome` -> `BiomeAccess.getBiome` in `ClientWorld.randomBlockDisplayTick` 19 of 25 tick samples, chunk data packets 38 ms;
  - 408 ms: first chest minecart drawn, class loading triggered in `Sprite.getTextureSpecificVertexConsumer` (41 samples only, so mostly out of reach as well);
  - 58 ms: ZakoOpt `ImmediateRing.allocate` -> `glMapBufferRange` (all 25 samples);
  - 60 ms: `BufferAllocator.grow` -> jemalloc realloc (17 samples);
  - 48 ms first chat open (`ChatScreen.<clinit>`, ChatPatches `ContextMenu`), 23 ms sending a command (fly-speed mod).
- Sampler fault found: going down the call tree kept 80% per step, which compounds, so `67x` was shown for a section with about 140 samples. Fixed in 0.2.2 (80% of the starting count).

## Optimizations (features that change the game, each with its own line in `config/overdrive.properties`)

| Feature | Since | What it does | Why |
|---|---|---|---|
| `priority` | 0.3.0 | `Overdrive.onInitializeClient` sets the render thread to `Thread.MAX_PRIORITY` (Windows: THREAD_PRIORITY_HIGHEST; the JVM honours Java priorities on Windows by default) | Fourth log: stalls of one or two Windows time slices in the entity pass while ZakoOpt's 8 helpers busy-wait. A higher-priority render thread takes a core from a normal-priority thread at once instead of queueing. Does not help if the render thread is waiting for a helper that lost its core. |
| `noyield` | 0.3.0 | `mixin/noyield/MinecraftClientYieldMixin` redirects the `Thread.yield()` call in `MinecraftClient.render` to nothing | Vanilla offers its core to any waiting thread after every frame; `Thread.yield` showed up in the "other" samples of several spikes. |

Effect of both is not measured yet; the 0.3.0 log will show it.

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

Every frame of 15 ms or more (not counting the FPS limiter) is followed by a `spike` block: the frame's sections, then up to eight lines of `samples x section: innermost call < caller < ...`, taken every 1 ms from the 5th ms of the frame on (the frame that enters a world included, although it starts on a menu). The lines are a pruned call tree per section: each names the deepest call that still holds at least 80% of its samples, and indented lines split the line above (parts with at least 20% of the section's samples, two levels deep). `[class loading]` and `[lambda linking]` stand for everything inside the class loader or call-site linker, so the next name is the code that triggered it. Only the first name of a line has its package. A `stalled` line follows the spike line when the render thread took 3 ms or more to hand over its stack or the sampler woke 3 ms or more late: a thread only hands over its stack while it runs Java code, so a long wait means it was not running or was inside the JVM (class loading, memory); the line also lists the other runnable threads by name without their number.

Every 30 s in a world a `profile` block follows: the same kind of call tree for all frames together (one look in five is kept for it, long frame or not), with shares of the render thread's time instead of counts, parts from 2.5%, up to 24 lines. This is what says where average FPS goes; spike blocks only cover long frames.

`tools/decode-log.py <log>` prints a log with the intermediary names replaced by Yarn names.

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
