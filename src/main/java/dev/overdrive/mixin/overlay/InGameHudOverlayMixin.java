package dev.overdrive.mixin.overlay;

import dev.overdrive.profiler.FrameProfiler;
import dev.overdrive.profiler.Snapshot;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the profiler numbers in the top-left corner; hidden with F1 and while F3 is open. */
@Mixin(InGameHud.class)
abstract class InGameHudOverlayMixin {
    @Shadow
    @Final
    private MinecraftClient client;

    @Unique
    private Snapshot overdrive$shown;
    @Unique
    private List<String> overdrive$lines;

    @Inject(method = "render", at = @At("TAIL"))
    private void overdrive$drawOverlay(DrawContext context, RenderTickCounter tickCounter, CallbackInfo ci) {
        Snapshot snapshot = FrameProfiler.latest();
        if (snapshot == null || client.options.hudHidden || client.getDebugHud().shouldShowDebugHud()) {
            return;
        }
        if (snapshot != overdrive$shown) {
            overdrive$shown = snapshot;
            overdrive$lines = snapshot.overlayLines();
        }

        TextRenderer font = client.textRenderer;
        int width = 0;
        for (String line : overdrive$lines) {
            width = Math.max(width, font.getWidth(line));
        }
        int lineHeight = font.fontHeight + 1;
        context.fill(2, 2, 2 + width + 6, 2 + overdrive$lines.size() * lineHeight + 5, 0xA0000000);
        int y = 5;
        for (String line : overdrive$lines) {
            context.drawTextWithShadow(font, line, 5, y, 0xFFFFFFFF);
            y += lineHeight;
        }
    }
}
