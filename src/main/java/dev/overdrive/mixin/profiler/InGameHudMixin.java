package dev.overdrive.mixin.profiler;

import dev.overdrive.profiler.FrameProfiler;
import dev.overdrive.profiler.Section;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
abstract class InGameHudMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void overdrive$hudBegin(CallbackInfo ci) {
        FrameProfiler.begin(Section.HUD);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void overdrive$hudEnd(CallbackInfo ci) {
        FrameProfiler.end(Section.HUD);
    }
}
