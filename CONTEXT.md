# Overdrive: project context

Last updated: 2026-11-30 (0.6.0)

## What this is

Overdrive is a client-side performance mod for Minecraft 1.21.4 on Fabric (OpenGL). Current version: 0.6.0. The working copy is `/Users/toby/work/coolthings-fps` (a clone of the GitHub repo; earlier copies `coolthings-base`, `coolthings-core`, `coolthings-try` and `coolthings-edit` are behind).

Goal: no lag spikes and steady frame times, without visible quality loss and without breaking other mods. The owner also asked for "+50% FPS in any case"; that is not promised and, as the logs show, not the problem: the game already runs at 250 to 1900 FPS, and what is felt are single long frames.

How it got here: the first plan was to move entity, particle and tick work from the single render thread onto idle CPU threads. ZakoOpt, which is installed on the target PC, turned out to do that already. So Overdrive became a measuring tool first (profiler, then spike sampler) and fixes only what the measurements name. The measurements removed the biggest spike source with a setting (ZGC), then named the next one: stalls of 15 to 35 ms in the entity pass, caused by ZakoOpt's busy-waiting helper threads. Since 0.3.1 Overdrive patches that (feature `helpers`), and the 0.3.1 log from the target PC shows those stalls gone (see "Sixth log").

## Where things stand (read this first)

1. Done: profiler and spike sampler; optimizations `noyield` (0.3.0), `helpers` (0.3.1), `preload` and `packets` (0.4.0), `strings` (0.5.0), see "Optimizations". `priority` (0.3.0) was removed again: vanilla already gives the render thread priority 10.
2. Done on the target PC: ZGC is on, GC pauses are gone.
3. The main repeating hitch is understood (see "Fifth log"): while ZakoOpt's 8 to 10 helper threads busy-wait during the entity pass, the render thread stalls for up to two Windows time slices (about 30 ms). `helpers` in 0.3.1 is the fix, and it works on the target PC (see "Sixth log"): the patch is in use against the real ZakoOpt 1.1.6, no `stalled` line names `zakoopt-worker` any more, and steady play has no frame above 8 ms.
4. The owner wants optimizations, not measuring rounds, and "+50% FPS everywhere". Told him several times that this is not attainable everywhere on his mod set. The sixth log shows why: a steady frame takes about 1 ms and no single part of it is above 13%.
5. What is left are moments, not steady cost (see "Sixth log"): the first 10 s after joining a world, the first use of something (class loading on the render thread, 20 to 70 ms once each per game start), rebuilding the world renderer after a settings change, opening menus.
6. 0.4.0 (2026-11-30) went at two of these: `preload` (first-use class loading) and `packets` (bursts of queued packets), and added the short log `logs/overdrive-summary.log`, which the owner now pastes whole (see "Seventh log"). `packets` is in use on the target PC (3 to 9 frames per 30 s leave work for the next frame). `preload` wrote no line at all in that log: its thread either never got past listing or loading classes, or stopped with an exception that only went to `latest.log`. Not explained yet.
7. The seventh log is the first from a crowded lobby (100 to 230 entities, 300 to 560 FPS) and the first with steady-state leads. 0.5.0 (2026-11-30) acts on the proven one, `strings`, and reports what the next round needs: `preload` says in both logs which stage it is in and for how long, and any exception; the flat list names real callers instead of `GlStateManager`; `alloc=` gives the render thread's allocation rate. 0.5.0 has NOT run in a real game yet.
   Waiting on the owner: `logs/overdrive-summary.log` from 0.5.0 in the same lobby. Look for: `render thread allocates` (was the heap growth of about 250 MB/s the banner strings?), the share of `blockEntities`, the `preload:` lines, and the callers of `glBindFramebuffer` (5 to 6% of the render thread) and `glClear` (3%).
   Advice given with the 0.5.0 report, results unknown: minimum memory = maximum memory in Prism (the heap grew from 2.5 to 8 GB during the first 35 s and the worst stalls, up to 69 ms, sit in that phase); try the same lobby without Iris if he does not use shaders (its entity batching is 11 to 16% of the render thread there); lower "Entity Distance" for crowded lobbies.
   Candidates not started: client-side entity brains (a villager or warden spawn packet builds a full AI brain on the client, 11 to 50 ms per join frame; risky, client code may read memories); skipping the depth sort of translucent entity quads (about 5%, can show blending errors, so only as an opt-in); skipping framebuffer binds that change nothing (`glBindFramebuffer` is 5 to 6%; risky, other mods bind with raw GL calls, so a remembered binding can be wrong; first see its callers in the 0.5.0 log).
   Unexplained long frames to watch for in the next log: `SpriteAtlasTexture.tickAnimatedSprites` 43 to 67 ms, ZakoOpt `ImmediateRing` `glMapBufferRange` 51 ms.
   Open question to him: what he pressed at 18:28:08 of the sixth log (five world renderer rebuilds in 2 s).
8. The owner does not want an FPS cap ("no fps capping", 2026-11-30). Do not suggest one again; the exact FPS limiter (old step 7) is dropped.
9. 0.6.0 (2026-11-30, evening). The owner asked what else can be done for "stable frame rate with no spike lag", said "we don't need to change minimal ram etc" (no advice about launcher settings; fixes have to be in the mod), then "do it all, but parts, 4 parts, do MAXIMUM STABILITY". No 0.5.0 log had arrived, so 0.6.0 is built on the seven logs above. Done, each with its own switch (see "Optimizations"):
   - `preload` hardened. The failure on the target PC could not be reproduced: in a launcher-style start on the Mac (`prodCheck`, see "How to build and test") with Fabric Loader 0.20.1, ZGC and 77 real mods (ZakoOpt 1.1.6, Sodium 0.6.13, Iris, ModernFix, DashLoader, Lithium ...) it lists 77,800 class names in 0.2 s and loads 9,000 classes ahead of use in 1.2 s. The lead "loader 0.20.1 has another class loader" is refuted: the test that failed against 0.20.1 failed because of a record file left by an earlier test run. Still unexplained on the target PC; the two ways it could have been stuck or stopped without a line are closed (it waits for the game's start for at most 3 minutes; a failed class listing no longer stops the loading; "off" is written to the logs too).
   - `heap` (new): grows the heap to 80% of its maximum in the background at start-up.
   - `brains` (new): 15 entity kinds get their brain without AI tasks in a client world.
   - `ring` (new): ZakoOpt's immediate ring buffers start at the size they reached last time.
   - `builders` (new): Sodium's chunk building threads run at normal priority. This is the least proven of the five: it follows from the mechanism in "Fifth log" (a below-normal thread that holds a lock gets no core while normal threads fill the CPU), not from a measurement. The plan "keep 2 CPU threads free" was dropped after reading Sodium: the owner runs 8 builder threads on 12, so a cap at 10 changes nothing, and a cap at 4 would halve chunk loading speed after every lobby hop.
   None of the five has run on the target PC. Waiting on the owner: `logs/overdrive-summary.log` from 0.6.0, from the second game start on (preload and ring need one start to record). Look for: `heap:` (how long growing took on Windows, and whether the 60 to 70 ms stalls of the first 35 s are gone), `preload:` lines, `brains:`, `ring:` lines (they give the time each buffer set-up took and whether it was first use or growth during play, which settles what the 50 to 63 ms `glMapBufferRange` frames were), `builders:`, and the `stalled` lines of the first 10 s after a join.
10. Repo state when this file was last saved: `master` holds 0.6.0, released as `v0.6.0`, nothing unpushed, no work in progress.

## Target PC and its settings

- i5-12400F (12 threads), RTX 3060, Windows 11, Java 25.0.1, 8 GB heap, plays without shaders, FPS uncapped, and the owner wants it that way: do not suggest a cap.
- About 100 mods, among them Sodium 0.6.13, Nvidium, Iris, ZakoOpt 1.1.6, Lithium, ModernFix, FerriteCore, ImmediatelyFast, Exordium, Enhanced Block Entities, EntityCulling, More Culling, DashLoader, Flashback, LambDynamicLights, 3D Skin Layers, Wavey Capes, Noxesium, Fabric Loader 0.20.1. The full list is in the header of every profile log.
- JVM arguments field in the launcher, as advised on 2026-11-30: `-Duser.language=en -XX:+UseZGC -XX:+AlwaysPreTouch --add-modules jdk.incubator.vector`. The logs since then show these `-X` options: `-XX:+UseZGC -XX:+AlwaysPreTouch -XX:+UnlockDiagnosticVMOptions -XX:-UseBASE64Intrinsics -XX:HeapDumpPath=... -Xms512m -Xmx8128m` (the launcher, Prism, appends the last ones).
- The i5-12400F has 6 cores with two threads each and no efficiency cores, so ZakoOpt's core pinning has nothing to pick and is off.
- Before that the field held a full G1 tuning set. Adding `-XX:+UseZGC` next to `-XX:+UseG1GC` stops the JVM with "Multiple garbage collectors selected", so always hand over the whole argument line, never "add this flag".

## How the work is done

- Small steps with a short report after each were the rule until 2026-11-30; since then the owner asks for long stretches of work per turn on this project, and for 0.6.0 "4 parts": several parts in one turn, a short report after each. Tests green before reporting, always.
- The owner does not want advice about launcher or game settings ("we don't need to change minimal ram etc", 2026-11-30): what can be done in the mod is done in the mod.
- The game cannot be started on the development Mac (see "Decisions and dead ends"), so every in-game check is a run by the owner on the target PC. He takes the jar from the GitHub release and pastes `logs/overdrive-profile.log` into the chat. A paste is cut at roughly 60 to 80 KB, which has been about 30 seconds of play; he has been asked several times to attach the file instead and has not. Since 0.4.0 ask for `logs/overdrive-summary.log` instead: it is written for pasting.
- Delivery of a new version: bump `mod_version` in `gradle.properties`, build, commit, push, `gh release create v<version> build/libs/overdrive-<version>.jar`. Plain `git push` has no credentials on the Mac; use `git -c credential.helper= -c credential.helper='!gh auth git-credential' push origin master`.
- Keep this file current after every step.

## Rules the mod follows

- Every optimization is a separate feature with an on/off line in `config/overdrive.properties`.
- A feature that is off, or that conflicts with an installed mod, is not applied at all.
- A hook that fails to attach never crashes the game (`required: false`, `defaultRequire: 0`).
- Depends only on Fabric Loader, not Fabric API.
- Patching another mod is allowed only as a `@Pseudo` mixin with string targets and `remap = false`, so it does nothing when that mod or method is absent; add a stand-in class with the same names under `src/test/java` and a `MixinApplyTest` row for it.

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
| 2h. Reporting 0.4.0: flat list of the hottest methods in each `profile` block, `heap=` per window, short log `logs/overdrive-summary.log` | Done, ran on the gaming PC (0.4.0) |
| 2i. Reporting 0.5.0: callers in the flat list, `alloc=` (render thread allocation rate), `preload` stage and exception lines, notes that arrive before the log opens are kept | Done, not yet run in a real game |
| 6. Spike removal for the hitches left after ZGC (see "Second log", "Fourth log", "Fifth log", "Sixth log") | 0.3.0 `noyield` (no visible effect), 0.3.1 `helpers` (confirmed on the gaming PC: entity-pass stalls gone), 0.4.0 `packets` (in use on the gaming PC) and `preload` (no sign of life there, see "Seventh log"), 0.5.0 `strings` (not yet run in a real game) |
| 7. Exact FPS limiter | Dropped: the owner does not want an FPS cap |
| 8. 0.6.0: `preload` hardened, `heap`, `brains`, `ring`, `builders`; `prodCheck` (the game started as a launcher starts it, on the Mac) | Done, checked in the tests and in `prodCheck` against the real mods; not yet run on the gaming PC |

Reading a 0.2.0 log: Minecraft's own classes appear under intermediary names (`class_761.method_22710`) because the game is not deobfuscated on the target PC. Translate them with `tools/decode-log.py` (it reads the Yarn mappings in `~/.gradle/caches/fabric-loom/1.21.4/`) before drawing conclusions. Mod classes keep their real names, and handlers merged in by other mods carry the mod id in the method name.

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
| `helpers` | 0.3.1 | `mixin/helpers/ZakoOptStreamMixin` (`@Pseudo`, target `zako.opt.particle.Workers$Stream`) replaces the `Thread.onSpinWait()` in ZakoOpt's helper loop `work()` with `compat/HelperIdle.idle()`: spin for 20 us without work, then `Thread.yield()` until 200 us, then 0.5 ms naps; the idle clock restarts when the helper enters `work()` or takes an item | Fifth log: the stalls. Idle helpers that sleep leave free cores, so a thread that holds a lock the render thread needs can finish at once. ZakoOpt's parallelism stays: while items keep coming a helper never gets past the spin phase. |
| `strings` | 0.5.0 | `mixin/strings/MultiPhaseStringMixin` (MixinExtras `@WrapMethod` on `RenderLayer$MultiPhase.toString`) keeps the text in a field after the first call. A layer is immutable, so the text never changes. | Seventh log: Iris 1.8.8 `MixinBannerRenderer` wraps every banner layer in a `TaggingRenderTypeWrapper` named `type.toString()` (read in the Iris jar with `javap`), once per layer of every banner in view per frame. One call builds 491 characters from 5.2 KB of garbage in about 0.33 us (measured on the Mac). `RenderLayer.toString` and `StringBuilder.append` under it show in `blockEntities` (8 to 18% of the frame near banners) and in two allocation stalls. |
| `preload` | 0.4.0 | `preload/Preloader`: a background thread (normal priority) waits until the loading screen is gone, notes which classes are loaded by then, and loads the classes listed in `<game dir>/overdrive/classes.txt` with `Class.forName(name, false, loader)`, i.e. without running their static setup. Every 30 s and at exit it rewrites that file with the classes loaded since the start-up. Candidates are the class files of the game jar, every mod (`ModContainer.getRootPaths`) and the jars on `java.class.path`; whether a class is loaded is asked from Fabric Loader's class loader (`findLoadedClassFwd` by reflection, else `FabricLauncherBase.getLauncher().isClassLoaded`). No mixins. | Sixth log: 20 to 70 ms frames spent in `[class loading]` the first time a hand, villager, chat or menu is used. Works from the second game start on. Static setup, lambda linking and the JIT still happen at first use. |
| `packets` | 0.4.0 | `mixin/packets/MinecraftClientTasksMixin` wraps the `runTasks()` call in `MinecraftClient.render` (MixinExtras `@WrapOperation`): while a world is shown (no loading overlay, no "Loading terrain" screen) queued tasks run one by one until `smooth/PacketBudget` says the frame's share is used up: as long as the game spent on everything else since the last share, at least 2 ms. The rest runs in the next frames in the same order; work that has waited 50 ms is run in one go. `ChunkBatchSizeCalculatorMixin` reads its clock through `PacketBudget.workClock`, which stands still while work waits, so the chunks-per-tick figure the client reports to the server does not drop. | Second and sixth logs: frames of 16 to 47 ms whose biggest part is `packets` (a batch of chunk data handled in one frame). Queued work keeps at least half of the render thread at any frame rate; at 30 FPS the share is a whole frame and nothing changes. |
| `heap` | 0.6.0 | `heap/HeapGrower`, no mixins: a background thread (normal priority) fills the heap with 8 MB arrays until the JVM has fetched 80% of the largest heap from the system (`Runtime.totalMemory`; the reserve is the larger of 1.5 GB and a fifth of the maximum), lets go of them and asks for a collection. Only with ZGC, a maximum of 3 GB or more, and a target below three quarters of the machine's memory. On Windows it stops when free memory or free commit space falls under 1.5 GB (ZGC lowers its largest heap for the session when a commit fails). Once a minute it checks the size; when the JVM has given back a quarter and the game uses less than half, it grows again at 1 GB/s. 8 MB arrays are "large objects" to ZGC: never copied, freed whole. | Seventh log: the launcher starts the game with `-Xms512m`; the heap grew from 2.5 to 8 GB during the first 35 s after the join and the worst stalls (up to 69 ms, nothing else runnable) are in that phase. With ZGC the thread that needs a new page fetches the memory, i.e. the render thread. The setting that does the same (minimum memory = maximum) is not wanted by the owner. In `prodCheck` with his memory settings: 1.4 to 6.5 GB in 0.3 s, 3 s later 0.5 GB in use and 6.5 GB still fetched. Not proven that fetching memory is what stalled; the `heap:` line and the next log's first minute will show. |
| `brains` | 0.6.0 | `mixin/brains/LivingEntityBrainMixin` wraps the `deserializeBrain` call in `LivingEntity.<init>` (`@WrapOperation`): in a client world, for the exact classes listed in `brains/ClientBrains` (villager, piglin, piglin brute, hoglin, zoglin, allay, armadillo, axolotl, camel, frog, goat, sniffer, tadpole, creaking, breeze), the brain is `createBrainProfile().deserialize(dynamic)`, which is the first thing each of their own set-ups does, plus the core and default activity the set-up ends with. The tasks, and for the villager the schedule, are left out. | Seventh log: a join frame of 153 ms with `VillagerEntity.initBrain` in 27 of 41 packet samples; lobbies use villagers as NPCs. Only a server runs a brain (`Brain.tick` takes a `ServerWorld`). All 15 set-ups were read in the decompiled 1.21.4: they only add tasks and set activities. Memories and sensors are the same, so `getOptionalRegisteredMemory` never throws where it did not before. Left alone: the warden (its memories are listed inside `WardenBrain.create`, not in `createBrainProfile`), subclasses (mods), single-player worlds, and brains read from NBT (`readCustomDataFromNbt`). 200 warm villagers: 12.8 ms with tasks, 2.2 ms without; cold, 100 villagers 15.6 to 18 ms against 3 ms. |
| `ring` | 0.6.0 | `mixin/ring/ZakoOptRingMixin` (`@Pseudo`, target `zako.opt.gl.ImmediateRing`): the constant 4194304 in `ring(VertexFormat)` goes through `compat/RingSizes.initial`, which returns the size that format's buffer reached in an earlier game start (`<game dir>/overdrive/ring-sizes.properties`, capped at 64 MB per frame); `allocate` is timed and every growth or slow set-up gets a `ring:` line in the logs. | Logs four to seven: one frame of 50 to 63 ms in `ImmediateRing.allocate` -> `glMapBufferRange`, a few seconds after the first join of every game start. ZakoOpt 1.1.6 (jar decompiled) starts each format's persistently mapped buffer at 3 x 4 MB and, when a frame needed more, replaces it at the end of the frame by one of up to 3 x 128 MB. With the remembered size the big buffer is made at the format's first draw (the first frames of a world, behind the loading screen). Whether the long frames were growth or a first use is not known; the `ring:` lines of the next log say. Works from the second game start on. |
| `builders` | 0.6.0 | `mixin/builders/SodiumChunkBuilderMixin` (`@Pseudo`, target Sodium's `ChunkBuilder`): the argument of `Thread.setPriority` in the constructor goes through `compat/BuilderPriority.of`: normal priority instead of Sodium's 3, on CPUs with 8 threads or more. | Fifth and sixth logs: stalls of 9 to 30 ms in the seconds after a join with all chunk builders runnable; one was seen waiting in jemalloc's `realloc`. Java priority 3 is "below normal" on Windows: while normal threads fill every CPU thread such a builder gets no time, and if it was stopped holding a lock (memory for a mesh), the render thread waits for it. Linux ignores Java priorities, so there builders always ran this way. The render thread stays at the highest priority. Not measured; the least certain feature. |
| `noyield` | 0.3.0 | `mixin/noyield/MinecraftClientYieldMixin` redirects the `Thread.yield()` call in `MinecraftClient.render` to nothing | Vanilla offers its core to any waiting thread after every frame; `Thread.yield` showed up in the "other" samples of several spikes. |

`noyield` showed no visible effect in the 0.3.0 log (stalls unchanged); it stays because it is free. `helpers` is confirmed by the 0.3.1 log ("Sixth log"). `packets` runs on the target PC; `preload` gave no sign of life there ("Seventh log"); `strings` and the four features of 0.6.0 are tested but have not run on the target PC.

`preload` since 0.6.0: waits for the game's start for at most 3 minutes (`awaitStart`), then goes ahead and says so; a failed class listing only stops the recording; when Fabric Loader offers no way to ask for loaded classes, that is written to the logs, not only to `latest.log`.

Risks to watch in the first 0.6.0 log and reports: `heap` making the first seconds of the start busy (expected: one thread) or the game using more memory in Task Manager from the start (expected: it holds what it would have fetched later); `brains` breaking a mod that reads tasks or the schedule of a client-side villager (none known); `ring` using more graphics memory from the first join on (what ZakoOpt reached anyway); `builders` changing how fast chunks appear.

Risks to watch in the first 0.4.0 log and reports: `packets` changing how fast chunks appear after a join or teleport (it should not: the reported chunk rate is compensated) or anything feeling delayed on a server; `preload` making the first seconds on the title screen busy (one thread, expected) or failing many classes (`preload:` line). Either is switched off with its line in `config/overdrive.properties`.

Removed: `priority` (0.3.0 only) set the render thread to `Thread.MAX_PRIORITY`. Vanilla `MinecraftClient.run` already does that when the CPU has more than 4 threads, so it changed nothing on the target PC.

Dead end, do not try: raising the priority of ZakoOpt's helpers. They busy-wait, so at high priority they would starve the very thread the render thread waits for. Lowering it is not safe either: a helper that holds an item could then be starved by ordinary threads while the render thread waits for that item.

## Fifth log (2026-11-30, 0.3.0, 18:01:39 to 18:02:08, cut again one second before the first `profile` block)

- The stalls are unchanged by `priority` and `noyield`: 15 to 36 ms frames that are all `entities`, about 100 in 30 s, frame lengths clustering at one and two Windows time slices (15.6 and 31.2 ms) plus a normal frame.
- New `stalled` lines: the render thread gave no stack for 5 to 28 ms while the sampler itself woke on time (about 1 ms late). So the whole JVM was not stopped (no safepoint); only the render thread was out of reach: not in a native call and not parked (both can be sampled), but waiting inside the JVM or the kernel.
- Runnable threads during the stalls: `8` to `10 zakoopt-worker` in nearly every one, often with `8 Chunk Render Task Executor`, up to `9 Worker-Main`, `3 scalablelux`: 20 to 30 runnable threads on 12 CPU threads. (ZakoOpt 1.1.6's pool is 8; a count of 10 means another `zakoopt-worker` family member exists.)
- One stall was visible because it happened in a native call: `BufferAllocator.grow` -> jemalloc `realloc`, 15 samples over 30 ms. A realloc does not take 30 ms by itself; it waited for jemalloc's lock.
- Mechanism that fits all of this: the render thread (priority 10 in vanilla) needs a lock (jemalloc arena, a JVM-internal one) that an ordinary thread holds, e.g. a chunk builder. That thread was taken off its core and cannot get one back, because ZakoOpt's helpers busy-wait on every core for the render thread to feed them. Nothing moves until Windows ends a helper's time slice. Windows without 24 queued models (helpers not started) have no such stalls even while chunks load.
- Fix shipped in 0.3.1: `helpers` (idle helpers leave their core).
- Other items: world entry 364 ms, of it `WorldRenderer.reload` -> Sodium `RenderSectionManager.<init>` 74 of 176 samples, and 114 of 176 inside the packet that starts the world; the next frame 166 ms (ZakoOpt `AmbientBiomes.biome` 19 of 27 tick samples, chunk packets, and restoring the chat log, `ChatLog.restore` -> `ChatHud.addVisibleMessage`, 10 samples); ZakoOpt `ImmediateRing.allocate` -> `glMapBufferRange` 53 ms again; first chat open 55 ms; starlight (`ScalableLux`) light updates in "other" after chunk packets.

## Sixth log (2026-11-30, 0.3.1, 18:26:40 to 18:28:10, cut inside the third `profile` block)

- `helpers` works. The `helpers:` line is there (the patch runs against the real ZakoOpt 1.1.6). Five `stalled` lines in 90 s, all in the first 8 s after joining, none names `zakoopt-worker`; the fifth log had about 100 stalled entity frames in 30 s. From 18:27:38 to 18:28:08, with 12 to 56 entities, no frame is above 8 ms at 800 to 1100 FPS.
- The stalls that remain (9, 15 and 19 ms, 18:26:47 to 18:26:48) have `8 Chunk Render Task Executor` runnable, plus Worker-Main, scalablelux and Netty threads: more runnable threads than the 12 CPU threads while chunks build after a join. Advice given, effect not measured: Sodium "Chunk Update Threads" 4, so that the builders do not fill every CPU thread.
- `profile` blocks (the first ones to arrive), shares of render-thread time in steady play: "other" 27 to 31%, nearly all inside `WorldRenderer.render`: the main pass lambda `method_62214` 9 to 13% outside the measured sections (the `Immediate.draw(layer)` calls, which under Iris go through `FullyBufferedMultiBufferSource` / `BufferSegmentRenderer.drawInner` and so miss the `bufferDraw` hook on `RenderLayer.draw`; block outline; framebuffer clears), the sky pass lambda `method_62215` 6 to 7%, `getEntitiesToRender` 4 to 5% (`EntityRenderer.shouldRender`). Then swap 9 to 15% (of it ZakoOpt `ImmediateRing.endFrame` 3 to 4%), Nvidium terrain draw 7 to 9%, HUD 6 to 8%, entities 4 to 6%, terrainSetup 4 to 6%. Nothing dominates, and the frame is about 1 ms, so there is no large steady win left to take.
- Hitches left, by kind:
  - Joining: 334 ms (Sodium `RenderSectionManager.<init>` 71 of 163 samples, Exordium buffer setup, hand), then 122 ms (chunk packets, ChatPatches `ChatLog.restore`, ZakoOpt `AmbientBiomes.biome`), then 15 to 47 ms frames from chunk data packets and starlight light updates on the render thread.
  - First use, class loading on the render thread, once per game start each: skinlayers3d hand mesh 68 ms, `VillagerClothingFeatureRenderer` 36 ms, Nvidium `IntOpenHashSet` iterator 34 ms, first chat screen 52 ms, pause menu 30 ms, block outline and uniforms 25 ms, falling block and lithium collections 27 ms.
  - ZakoOpt `ImmediateRing.allocate` -> `glMapBufferRange` 63 ms, once, three seconds after joining (same as in logs four and five).
  - `glfwSwapBuffers` 59 and 25 ms, once each; inside the driver, cause unknown.
  - `SoundEngine.isDeviceUnavailable` (`alcGetInteger`) 35 ms in one tick.
  - World renderer rebuilds (`WorldRenderer.reload` -> Sodium `initRenderer`, Nvidium pipeline delete and create), 35 to 130 ms each: at 18:27:21 and 18:27:35 from the Sodium options screen, and five in a row at 18:28:08 to 18:28:10 from input events with no screen open (F3+A, or a key that changes a video setting; asked the owner).
  - Menus: Mod Menu list 35 and 52 ms, Sodium options screen 78 ms.

## Seventh log (2026-11-30, 0.4.0, 19:03:26 to 19:06:34; the summary log whole, the profile log cut at 19:04:34)

- First log from a crowded lobby: 100 to 230 entities, 300 to 560 FPS, average frame 1.7 to 3.1 ms. `packets` works (3 to 9 deferrals per 30 s, longest wait 44 ms at the join, 1 to 5 ms later). After the first minute two blocks of 30 s have no frame above 7.2 ms.
- No `preload:` line in either log, although the note is written whether or not anything was loaded. Unexplained; 0.5.0 reports its stage.
- The heap fills at about 250 MB/s (`heap=` goes from about 950 MB to 7.5 GB in 30 s, then drops) and, with `-Xms512m`, was grown from 2.5 to 8 GB during the first 35 s (`heap=3618/3618MB`: used equals committed). The worst stalls are in that phase: 69 ms with nothing else runnable at 19:03:50, 8 to 10 ms later inside string allocations. With ZGC a thread that cannot get memory waits inside the JVM, which is exactly a `stalled` line.
- Where the allocations come from, as far as seen: `RenderLayer$MultiPhase.toString` under `blockEntities` (Iris, per banner layer per frame, fixed by `strings`), and `MutableText.toString` under `hud` (Exordium's scoreboard check, `String.valueOf(ScoreboardState)`; it runs at Exordium's poll rate, not every frame, so it is left alone).
- Steady cost in the lobby (profile blocks): "other" 27 to 37%, of it Iris' entity batching (`beginTranslucents` handler in `WorldRenderer.renderMain`) 11 to 16%: drawing the batches 7%, `SegmentedBufferBuilder.getSegments` 6% (ending the buffers and depth-sorting translucent quads: `MergeSort` 1 to 3%, `InsertionSort` 1%, `BuiltBuffer.collectCentroids` 1%), sky 3 to 4%, `getEntitiesToRender` 5%. Entities 12 to 37% (Sodium `MatrixHelper.transformNormal` 2 to 4%, vertex serializers, item quads). Block entities 3 to 18%, mostly banners (`BannerBlockEntityRenderer.renderCanvas` 5%). GL calls in the flat list: `glfwSwapBuffers` 4 to 6%, `glBindFramebuffer` 5 to 6% in total, `glClear` 2 to 3%, `glDrawElements*` 4 to 5%, `glBlitFramebuffer` 2%, `glfwPollEvents` 3%, Nvidium `glFenceSync` 2%; their callers were hidden behind `GlStateManager` in 0.4.0's list.
- Long frames: join 686 ms (`onGameJoin` 135 of 256 samples, `WorldRenderer.setWorld` 79) and 153 ms (`VillagerEntity.initBrain` 27 of 41 packet samples: the client builds a full AI brain per villager); a warden spawn 37 ms of packets (`WardenBrain.create`); `SpriteAtlasTexture.tickAnimatedSprites` 43, 52 and 67 ms in three ticks in a row at 19:04:52, cause unknown; ZakoOpt `ImmediateRing` `glMapBufferRange` 51 ms; one `glDrawElements` 47 ms; a world renderer rebuild 118 ms at 19:03:40; Mod Menu and chat screens.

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
- `build` also runs the tests (62), on ZGC with a 4 GB heap (`build.gradle`), the collector of the target PC. `MixinApplyTest` loads the real game classes through Fabric Loader and checks that every hook is called from the game method it targets. Add a row there for each new mixin.
- `prodCheck` (0.6.0): `JAVA_HOME=... ./gradlew prodCheck -Ploader_version=0.20.1` starts the game the way a launcher does: the released game with intermediary names, the built mod jar, every jar in `prod-mods/` (not in git; 77 real mods fetched from Modrinth with `api.modrinth.com/v2/project/<slug>/version?game_versions=["1.21.4"]&loaders=["fabric"]`, among them ZakoOpt 1.1.6 and Sodium 0.6.13; the ones that did not fit are in `prod-mods-off/`), ZGC and `-Xms512m -Xmx8128m`. A second mod, `src/prodcheck`, runs inside it before the window is created (the Mac has no desktop session, see "Decisions and dead ends"), prints `[prodcheck]` lines and ends the game: the heap growing, a whole preload round, every patched class loaded and initialized (so a patch that produced unsound code fails here; the list is `prodCheckClasses` in `build.gradle`, the transformed classes land in `build/prod-run/.mixin.out`), and villager, piglin, allay and warden built in a client world and in another one. The real mods need Fabric Loader 0.17 to 0.19.5, hence `-Ploader_version=0.20.1` (the owner's version); the mod itself is built against 0.16.14. This is the only check against the real ZakoOpt and Sodium jars; the tests use stand-ins.
- `ClientBrainTest` builds the game's real entities in a shell world (an instance without constructor, with only `isClient` and `properties` set); `HeapGrowerTest` grows the test JVM's real heap; `RingSizesTest` and `BuilderPriorityTest` run the patches in stand-ins for ZakoOpt's and Sodium's classes.
- `PacketBudgetTest` runs the mixin's loop on a real `ThreadExecutor` of the game. `PreloaderTest` runs a whole session against Fabric Loader's real class loader and starts the real background thread; `RenderLayerStringTest` checks the cache on the game's real render layers; the two classes it needs unloaded live in `src/test/java/dev/overdrive/preload/unloaded`, which `build.gradle` hides from JUnit, because JUnit loads every class it is shown.
- Production jars carry no refmap: Loom rewrites the mixin annotation strings to intermediary names in place. To check a target, run `javap -v` on the mixin class in the built jar.
- Versions: Minecraft 1.21.4, Yarn 1.21.4+build.8, Fabric Loader 0.16.14, Gradle 9.8.2.

## Code layout

- `src/main/java/dev/overdrive/Overdrive.java`: client entry point.
- `config/Feature.java`: list of switchable features (key, default, conflicting mod ids).
- `config/OverdriveConfig.java`: reads and writes `config/overdrive.properties`.
- `mixin/OverdriveMixinPlugin.java`: applies a mixin only when the feature named by its sub-package (`dev.overdrive.mixin.<feature key>`) is enabled.
- `profiler/`: `FrameProfiler` (splits render-thread time into sections, 2-second windows, keeps the section split of the longest frame), `GcClock` (GC pause time), `SpikeSampler` (call stacks of long frames), `Section`, `Snapshot` (numbers for overlay and log), `ProfileLog` (writes `logs/overdrive-profile.log` and `logs/overdrive-summary.log`), `Summary` (what goes into the short log).
- `mixin/profiler/`: the measuring hooks. `mixin/overlay/`: the on-screen box.
- `mixin/noyield/MinecraftClientYieldMixin.java`: feature `noyield`.
- `preload/`: feature `preload`: `ClassIndex` (class names in the game, mods and libraries), `LoadedClasses` (asks the class loader), `Preloader` (the thread, the record file).
- `smooth/PacketBudget.java` and `mixin/packets/`: feature `packets`.
- `mixin/strings/MultiPhaseStringMixin.java`: feature `strings`.
- `mixin/helpers/ZakoOptStreamMixin.java` and `compat/HelperIdle.java`: feature `helpers`, the patch of ZakoOpt's helper loop.
- `heap/HeapGrower.java`: feature `heap`.
- `brains/ClientBrains.java` and `mixin/brains/LivingEntityBrainMixin.java`: feature `brains`.
- `compat/RingSizes.java` and `mixin/ring/ZakoOptRingMixin.java`: feature `ring`.
- `compat/BuilderPriority.java` and `mixin/builders/SodiumChunkBuilderMixin.java`: feature `builders`.
- `src/test/java/zako/opt/particle/Workers.java`, `src/test/java/zako/opt/gl/ImmediateRing.java`, `src/test/java/net/caffeinemc/.../ChunkBuilder.java`: stand-ins for ZakoOpt's and Sodium's classes, so their patches can be tested without those mods.
- `src/prodcheck/`: the second mod of the `prodCheck` task.
- `tools/decode-log.py`: turns the intermediary names in a profile log into Yarn names.

## Profiler sections

Times are exclusive averages in ms per frame. Each log line ends with `gc=` (GC pause ms in the window) and `worst frame:` (the sections of the longest frame in ms, the GC pause inside it, and the entity that took longest to draw in it when that is 1 ms or more).

Every frame of 15 ms or more (not counting the FPS limiter) is followed by a `spike` block: the frame's sections, then up to eight lines of `samples x section: innermost call < caller < ...`, taken every 1 ms from the 5th ms of the frame on (the frame that enters a world included, although it starts on a menu). The lines are a pruned call tree per section: each names the deepest call that still holds at least 80% of its samples, and indented lines split the line above (parts with at least 20% of the section's samples, two levels deep). `[class loading]` and `[lambda linking]` stand for everything inside the class loader or call-site linker, so the next name is the code that triggered it. Only the first name of a line has its package. A `stalled` line follows the spike line when the render thread took 3 ms or more to hand over its stack or the sampler woke 3 ms or more late: a thread only hands over its stack while it runs Java code, so a long wait means it was not running or was inside the JVM (class loading, memory); the line also lists the other runnable threads by name without their number.

Every 30 s in a world a `profile` block follows: the same kind of call tree for all frames together (one look in five is kept for it, long frame or not), with shares of the render thread's time instead of counts, parts from 2.5%, up to 24 lines. This is what says where average FPS goes; spike blocks only cover long frames.

Since 0.4.0 a profile block ends with `hottest methods:`, a flat list (up to 14 lines, from 1% of the samples) of `section: innermost call < callers`. Since 0.5.0 the callers are the two nearest ones that are game or mod code (libraries, `GlStateManager`, `RenderSystem` and recursion skipped), taken from the chain the method was reached through most often, with `(NN% via these)` when there were other chains; in 0.4.0 it was one caller and usually just `GlStateManager`. It names costs that are spread over many callers, which the tree cuts off. LWJGL's bare native-call stubs are skipped, so a GL call shows as `GL11C.nglDrawElements`, and class loading and lambda linking count as the innermost call. A `packets:` line before the block says how many frames left queued work for the next frame and the longest wait. A `preload:` line appears once, after the title screen. Every window line ends with `heap=used/committedMB` and, since 0.5.0, `alloc=NNMB/s`, what the render thread alone allocated in that window. `preload:` lines (0.5.0): the number of class names found, the result, `preload stopped while ...: exception` if it failed, and in every profile block its current stage and how long it has been in it while it is not finished.

`logs/overdrive-summary.log` (0.4.0) is the same information cut down for pasting: every 30 s one line of frame rate (average, lowest 2 s window, slowest 1%, longest frame, number and total of long frames, entities, GC, heap), one line with the average frame split by section, the three longest frames with the first line of their call tree, the `packets:` line and the hottest methods (12 lines).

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
- Published 2026-11-30: public repo https://github.com/Nomadvorga/overdrive (branch `master`), each version is a release there with its jar (`v0.1.0` to `v0.5.0`).
- With `required: false` a hook that fails to attach only warns, so a green build does not prove a mixin applies; the `MixinApplyTest` row is the proof.
- MixinExtras comes with Fabric Loader and is used (`@WrapOperation`, `@WrapMethod`, `@ModifyExpressionValue`); no extra dependency is needed for it.
- The game's own sources for reading: Vineflower (`~/work/phazeclient/.port/mc/vineflower.jar`) on the Yarn-named jar under `~/.gradle/caches/fabric-loom/minecraftMaven/net/minecraft/minecraft-merged/1.21.4-net.fabricmc.yarn.../`; the output was in `/tmp/od-mcsrc/out` (may be gone, takes a few minutes to redo). ZakoOpt 1.1.6 and Sodium 0.6.13 were read the same way from the jars in `prod-mods/`.
- Tests share one JVM and one working folder (`build/test-run`): a test must not leave files there for the next run (the preload record did, and made `PreloaderTest` fail on every second run) and must not assume how large the heap is.
- A record written by a background thread per change needs the writer to read the state when its turn comes, not when it was started; otherwise an older state can land last (`RingSizes.saveLatest`).
- Not touched: Exordium's scoreboard `toString` check (runs at Exordium's poll rate, not per frame); the priority of ZakoOpt's helper threads and of the render thread (no effect, vanilla already sets the latter).
