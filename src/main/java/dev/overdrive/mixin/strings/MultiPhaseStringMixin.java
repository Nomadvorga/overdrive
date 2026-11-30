package dev.overdrive.mixin.strings;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * A render layer's text form names every one of its settings: about 500 characters, built from 5 KB of temporary
 * objects, and the same every time because a layer never changes. Iris asks for it every frame for every layer of
 * every banner in view (it uses the text as the name of a wrapper layer). Built once per layer, it costs nothing
 * after that.
 */
@Mixin(targets = "net.minecraft.client.render.RenderLayer$MultiPhase")
abstract class MultiPhaseStringMixin {
    @Unique
    private String overdrive$string;

    @WrapMethod(method = "toString")
    private String overdrive$cachedString(Operation<String> build) {
        String string = overdrive$string;
        if (string == null) {
            string = build.call();
            overdrive$string = string;
        }
        return string;
    }
}
