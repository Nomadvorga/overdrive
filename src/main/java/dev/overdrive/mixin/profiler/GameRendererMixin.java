package dev.overdrive.mixin.profiler;

import dev.overdrive.profiler.FrameProfiler;
import dev.overdrive.profiler.Section;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(method = "renderHand", at = @At("HEAD"))
    private void overdrive$handBegin(CallbackInfo ci) {
        FrameProfiler.begin(Section.HAND);
    }

    @Inject(method = "renderHand", at = @At("RETURN"))
    private void overdrive$handEnd(CallbackInfo ci) {
        FrameProfiler.end(Section.HAND);
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screen/Screen;renderWithTooltip(Lnet/minecraft/client/gui/DrawContext;IIF)V"))
    private void overdrive$screenBegin(CallbackInfo ci) {
        FrameProfiler.begin(Section.SCREEN);
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screen/Screen;renderWithTooltip(Lnet/minecraft/client/gui/DrawContext;IIF)V",
            shift = At.Shift.AFTER))
    private void overdrive$screenEnd(CallbackInfo ci) {
        FrameProfiler.end(Section.SCREEN);
    }
}
