package dev.overdrive.mixin.noyield;

import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(MinecraftClient.class)
abstract class MinecraftClientYieldMixin {
    /**
     * The game calls {@code Thread.yield()} after every frame, which offers its core to any thread that is waiting.
     * When one takes it, the render thread waits for a core itself, up to a time slice.
     */
    @Redirect(method = "render(Z)V", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;yield()V", remap = false))
    private void overdrive$keepCore() {
    }
}
