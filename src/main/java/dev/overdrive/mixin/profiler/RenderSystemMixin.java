package dev.overdrive.mixin.profiler;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.overdrive.profiler.FrameProfiler;
import dev.overdrive.profiler.Section;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Time the FPS limiter sleeps, so a frame cap does not look like slow rendering. */
@Mixin(value = RenderSystem.class, remap = false)
abstract class RenderSystemMixin {
    @Inject(method = "limitDisplayFPS", at = @At("HEAD"))
    private static void overdrive$limitBegin(int fps, CallbackInfo ci) {
        FrameProfiler.begin(Section.FPS_LIMIT);
    }

    @Inject(method = "limitDisplayFPS", at = @At("RETURN"))
    private static void overdrive$limitEnd(int fps, CallbackInfo ci) {
        FrameProfiler.end(Section.FPS_LIMIT);
    }
}
