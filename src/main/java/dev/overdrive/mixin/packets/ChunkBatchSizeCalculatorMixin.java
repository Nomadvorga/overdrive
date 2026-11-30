package dev.overdrive.mixin.packets;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.overdrive.smooth.PacketBudget;
import net.minecraft.client.network.ChunkBatchSizeCalculator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChunkBatchSizeCalculator.class)
abstract class ChunkBatchSizeCalculatorMixin {
    /** Without this the server would be told that chunks take longer, and would send fewer of them per tick. */
    @ModifyExpressionValue(method = {"<init>", "onStartChunkSend", "onChunkSent"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Util;getMeasuringTimeNano()J"))
    private long overdrive$workClock(long now) {
        return PacketBudget.workClock(now);
    }
}
