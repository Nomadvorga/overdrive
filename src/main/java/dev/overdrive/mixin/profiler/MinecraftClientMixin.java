package dev.overdrive.mixin.profiler;

import dev.overdrive.profiler.FrameProfiler;
import dev.overdrive.profiler.Section;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
abstract class MinecraftClientMixin {
    @Shadow
    public ClientWorld world;

    @Inject(method = "render(Z)V", at = @At("HEAD"))
    private void overdrive$frameStart(boolean tick, CallbackInfo ci) {
        FrameProfiler.frameStart(world != null);
    }

    @Inject(method = "tick()V", at = @At("HEAD"))
    private void overdrive$tickBegin(CallbackInfo ci) {
        FrameProfiler.begin(Section.TICK);
    }

    @Inject(method = "tick()V", at = @At("RETURN"))
    private void overdrive$tickEnd(CallbackInfo ci) {
        FrameProfiler.end(Section.TICK);
    }

    // The three below are hooked where render() calls them, so they still measure when another mod replaces the callee.

    @Inject(method = "render(Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MinecraftClient;runTasks()V"))
    private void overdrive$packetsBegin(boolean tick, CallbackInfo ci) {
        FrameProfiler.begin(Section.PACKETS);
    }

    @Inject(method = "render(Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MinecraftClient;runTasks()V", shift = At.Shift.AFTER))
    private void overdrive$packetsEnd(boolean tick, CallbackInfo ci) {
        FrameProfiler.end(Section.PACKETS);
    }

    @Inject(method = "render(Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gl/Framebuffer;draw(II)V"))
    private void overdrive$blitBegin(boolean tick, CallbackInfo ci) {
        FrameProfiler.begin(Section.BLIT);
    }

    @Inject(method = "render(Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gl/Framebuffer;draw(II)V", shift = At.Shift.AFTER))
    private void overdrive$blitEnd(boolean tick, CallbackInfo ci) {
        FrameProfiler.end(Section.BLIT);
    }

    @Inject(method = "render(Z)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;limitDisplayFPS(I)V", remap = false))
    private void overdrive$limitBegin(boolean tick, CallbackInfo ci) {
        FrameProfiler.begin(Section.FPS_LIMIT);
    }

    @Inject(method = "render(Z)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;limitDisplayFPS(I)V", remap = false,
                    shift = At.Shift.AFTER))
    private void overdrive$limitEnd(boolean tick, CallbackInfo ci) {
        FrameProfiler.end(Section.FPS_LIMIT);
    }
}
