package dev.overdrive.mixin.helpers;

import dev.overdrive.compat.HelperIdle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ZakoOpt's helper threads (multithreaded models and particles) busy-wait in {@code Stream.work()} from the moment
 * a pass has enough work until it ends. See {@link HelperIdle} for why that stalls frames and what replaces it.
 */
@Pseudo
@Mixin(targets = "zako.opt.particle.Workers$Stream", remap = false)
abstract class ZakoOptStreamMixin {
    @Inject(method = "work", at = @At("HEAD"), remap = false)
    private void overdrive$helperStarts(CallbackInfo ci) {
        HelperIdle.busy();
    }

    // ZakoOpt 1.x runs the item right in work(), 2.x in runItem().
    @Inject(method = "work", at = @At(value = "INVOKE", target = "Ljava/util/function/IntConsumer;accept(I)V"), remap = false)
    private void overdrive$helperWorks(CallbackInfo ci) {
        HelperIdle.busy();
    }

    @Inject(method = "runItem", at = @At("HEAD"), remap = false)
    private void overdrive$helperRuns(int item, CallbackInfo ci) {
        HelperIdle.busy();
    }

    @Redirect(method = "work", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;onSpinWait()V"), remap = false)
    private void overdrive$helperIdles() {
        HelperIdle.idle();
    }
}
