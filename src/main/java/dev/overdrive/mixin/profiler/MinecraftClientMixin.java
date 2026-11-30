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
}
