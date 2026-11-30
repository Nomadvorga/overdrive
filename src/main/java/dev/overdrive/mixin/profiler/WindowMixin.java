package dev.overdrive.mixin.profiler;

import dev.overdrive.profiler.FrameProfiler;
import dev.overdrive.profiler.Section;
import net.minecraft.client.util.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Time inside the buffer swap is the CPU waiting for the GPU or for vsync. */
@Mixin(Window.class)
abstract class WindowMixin {
    @Inject(method = "swapBuffers", at = @At("HEAD"))
    private void overdrive$swapBegin(CallbackInfo ci) {
        FrameProfiler.begin(Section.SWAP);
    }

    @Inject(method = "swapBuffers", at = @At("RETURN"))
    private void overdrive$swapEnd(CallbackInfo ci) {
        FrameProfiler.end(Section.SWAP);
    }
}
