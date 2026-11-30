package dev.overdrive.mixin.brains;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.serialization.Dynamic;
import dev.overdrive.brains.ClientBrains;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.brain.Brain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
abstract class LivingEntityBrainMixin {
    @Shadow
    protected abstract Brain.Profile<?> createBrainProfile();

    /** See {@link ClientBrains}: in a client world the known entities get their brain without its tasks. */
    @WrapOperation(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/entity/LivingEntity;deserializeBrain(Lcom/mojang/serialization/Dynamic;)"
                    + "Lnet/minecraft/entity/ai/brain/Brain;"))
    private Brain<?> overdrive$clientBrain(LivingEntity entity, Dynamic<?> dynamic, Operation<Brain<?>> withTasks) {
        if (ClientBrains.applies(entity)) {
            // What every one of these entities does first in its own set-up, before it adds the tasks.
            return ClientBrains.withoutTasks(entity, createBrainProfile().deserialize(dynamic));
        }
        return withTasks.call(entity, dynamic);
    }
}
