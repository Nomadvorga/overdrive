package dev.overdrive.mixin.profiler;

import dev.overdrive.profiler.FrameProfiler;
import dev.overdrive.profiler.Section;
import java.util.List;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
abstract class WorldRendererMixin {
    @Inject(method = {"setupTerrain", "updateChunks"}, at = @At("HEAD"))
    private void overdrive$terrainSetupBegin(CallbackInfo ci) {
        FrameProfiler.begin(Section.TERRAIN_SETUP);
    }

    @Inject(method = {"setupTerrain", "updateChunks"}, at = @At("RETURN"))
    private void overdrive$terrainSetupEnd(CallbackInfo ci) {
        FrameProfiler.end(Section.TERRAIN_SETUP);
    }

    @Inject(method = "renderLayer", at = @At("HEAD"))
    private void overdrive$terrainDrawBegin(CallbackInfo ci) {
        FrameProfiler.begin(Section.TERRAIN_DRAW);
    }

    @Inject(method = "renderLayer", at = @At("RETURN"))
    private void overdrive$terrainDrawEnd(CallbackInfo ci) {
        FrameProfiler.end(Section.TERRAIN_DRAW);
    }

    @Inject(method = "renderEntities", at = @At("HEAD"))
    private void overdrive$entitiesBegin(MatrixStack matrices, VertexConsumerProvider.Immediate immediate, Camera camera,
            RenderTickCounter tickCounter, List<Entity> entities, CallbackInfo ci) {
        FrameProfiler.entitiesRendered(entities.size());
        FrameProfiler.begin(Section.ENTITIES);
    }

    @Inject(method = "renderEntities", at = @At("RETURN"))
    private void overdrive$entitiesEnd(CallbackInfo ci) {
        FrameProfiler.end(Section.ENTITIES);
    }

    @Inject(method = "renderEntity", at = @At("HEAD"))
    private void overdrive$entityBegin(CallbackInfo ci) {
        FrameProfiler.entityBegin();
    }

    @Inject(method = "renderEntity", at = @At("RETURN"))
    private void overdrive$entityEnd(Entity entity, double cameraX, double cameraY, double cameraZ, float tickDelta,
            MatrixStack matrices, VertexConsumerProvider vertexConsumers, CallbackInfo ci) {
        FrameProfiler.entityEnd(entity.getType());
    }

    @Inject(method = "renderBlockEntities", at = @At("HEAD"))
    private void overdrive$blockEntitiesBegin(CallbackInfo ci) {
        FrameProfiler.begin(Section.BLOCK_ENTITIES);
    }

    @Inject(method = "renderBlockEntities", at = @At("RETURN"))
    private void overdrive$blockEntitiesEnd(CallbackInfo ci) {
        FrameProfiler.end(Section.BLOCK_ENTITIES);
    }
}
