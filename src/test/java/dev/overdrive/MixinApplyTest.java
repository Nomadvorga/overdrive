package dev.overdrive;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Loads each mixin target through Fabric Loader and checks, in the class Mixin
 * produced, that every hook is really called from the game method it targets.
 * The build sets mixin.debug.export so the transformed classes land in .mixin.out.
 */
class MixinApplyTest {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "net.minecraft.client.MinecraftClient | render>frameStart tick>tickBegin tick>tickEnd"
            + " render>packetsBegin render>packetsEnd render>blitBegin render>blitEnd render>limitBegin render>limitEnd"
            + " render>keepCore render>budgetTasks",
        "net.minecraft.client.network.ChunkBatchSizeCalculator | <init>>workClock onStartChunkSend>workClock"
            + " onChunkSent>workClock",
        "net.minecraft.client.render.WorldRenderer | setupTerrain>terrainSetupBegin setupTerrain>terrainSetupEnd"
            + " updateChunks>terrainSetupBegin updateChunks>terrainSetupEnd"
            + " renderLayer>terrainDrawBegin renderLayer>terrainDrawEnd"
            + " renderEntities>entitiesBegin renderEntities>entitiesEnd"
            + " renderEntity>entityBegin renderEntity>entityEnd"
            + " renderBlockEntities>blockEntitiesBegin renderBlockEntities>blockEntitiesEnd",
        "net.minecraft.client.particle.ParticleManager | renderParticles>particlesBegin renderParticles>particlesEnd",
        "net.minecraft.client.render.RenderLayer | draw>drawBegin draw>drawEnd",
        "net.minecraft.client.gui.hud.InGameHud | render>hudBegin render>hudEnd render>drawOverlay",
        "net.minecraft.client.util.Window | swapBuffers>swapBegin swapBuffers>swapEnd",
        "com.mojang.blaze3d.systems.RenderSystem | pollEvents>eventsBegin pollEvents>eventsEnd",
        "net.minecraft.client.render.GameRenderer | renderHand>handBegin renderHand>handEnd"
            + " render>screenBegin render>screenEnd",
        "net.minecraft.client.render.RenderLayer$MultiPhase | toString>cachedString",
        "zako.opt.particle.Workers$Stream | work>helperStarts work>helperWorks work>helperIdles",
        "net.minecraft.entity.LivingEntity | <init>>clientBrain",
        "zako.opt.gl.ImmediateRing | ring>ringSize allocate>ringAllocBegin allocate>ringAllocEnd",
        "net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkBuilder | <init>>builderPriority",
    })
    void hooksAreCalledFromTheirTargets(String target, String expected) throws Exception {
        Class.forName(target, false, getClass().getClassLoader());

        assertEquals(new TreeSet<>(Set.of(expected.split(" "))), hooksIn(target));
    }

    /** "gameMethod>hookName" for every call from a game method to one of our handlers. */
    private static Set<String> hooksIn(String target) throws IOException {
        Path exported = Path.of(".mixin.out", "class", target.replace('.', '/') + ".class");
        ClassNode node = new ClassNode();
        new ClassReader(Files.readAllBytes(exported)).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        String marker = "overdrive$";
        Set<String> found = new TreeSet<>();
        for (MethodNode method : node.methods) {
            if (method.name.contains(marker)) {
                continue;
            }
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof MethodInsnNode call && call.name.contains(marker)) {
                    found.add(method.name + ">" + call.name.substring(call.name.indexOf(marker) + marker.length()));
                }
            }
        }
        return found;
    }
}
