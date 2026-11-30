package dev.overdrive.mixin.profiler;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.overdrive.profiler.FrameProfiler;
import dev.overdrive.profiler.Section;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Window and input events are handled inside the buffer swap; this tells them apart from waiting on the GPU. */
@Mixin(value = RenderSystem.class, remap = false)
abstract class RenderSystemMixin {
    @Inject(method = "pollEvents", at = @At("HEAD"))
    private static void overdrive$eventsBegin(CallbackInfo ci) {
        FrameProfiler.begin(Section.EVENTS);
    }

    @Inject(method = "pollEvents", at = @At("RETURN"))
    private static void overdrive$eventsEnd(CallbackInfo ci) {
        FrameProfiler.end(Section.EVENTS);
    }
}
