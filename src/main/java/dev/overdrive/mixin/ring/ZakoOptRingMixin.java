package dev.overdrive.mixin.ring;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.overdrive.compat.RingSizes;
import net.minecraft.client.render.VertexFormat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ZakoOpt's immediate ring starts every buffer at 4 MB per frame and replaces it by a larger one in the middle of
 * play. See {@link RingSizes}: the starting size becomes the size the buffer reached last time.
 */
@Pseudo
@Mixin(targets = "zako.opt.gl.ImmediateRing", remap = false)
abstract class ZakoOptRingMixin {
    @ModifyExpressionValue(method = "ring", at = @At(value = "CONSTANT", args = "intValue=4194304"), remap = false)
    private static int overdrive$ringSize(int theirs, @Local(argsOnly = true) VertexFormat format) {
        return RingSizes.initial(theirs, format.toString());
    }

    @Inject(method = "allocate", at = @At("HEAD"), remap = false)
    private static void overdrive$ringAllocBegin(CallbackInfo ci) {
        RingSizes.allocating();
    }

    @Inject(method = "allocate", at = @At("RETURN"), remap = false)
    private static void overdrive$ringAllocEnd(CallbackInfo ci, @Local(argsOnly = true) VertexFormat format,
            @Local(argsOnly = true) int segmentBytes) {
        RingSizes.allocated(format.toString(), segmentBytes);
    }
}
