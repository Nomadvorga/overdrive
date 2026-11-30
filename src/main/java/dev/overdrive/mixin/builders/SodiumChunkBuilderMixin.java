package dev.overdrive.mixin.builders;

import dev.overdrive.compat.BuilderPriority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Sodium starts its chunk building threads below normal priority; see {@link BuilderPriority} for what that costs. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkBuilder", remap = false)
abstract class SodiumChunkBuilderMixin {
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;setPriority(I)V"), remap = false)
    private int overdrive$builderPriority(int theirs) {
        return BuilderPriority.of(theirs);
    }
}
