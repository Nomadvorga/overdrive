package dev.overdrive.mixin.profiler;

import dev.overdrive.profiler.FrameProfiler;
import dev.overdrive.profiler.Section;
import net.minecraft.client.render.RenderLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Times the upload and draw call of buffered geometry: entities, particles, text and the like. */
@Mixin(RenderLayer.class)
abstract class RenderLayerMixin {
    @Inject(method = "draw", at = @At("HEAD"))
    private void overdrive$drawBegin(CallbackInfo ci) {
        FrameProfiler.begin(Section.BUFFER_DRAW);
    }

    @Inject(method = "draw", at = @At("RETURN"))
    private void overdrive$drawEnd(CallbackInfo ci) {
        FrameProfiler.end(Section.BUFFER_DRAW);
    }
}
