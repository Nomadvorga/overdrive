package dev.overdrive.mixin.packets;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.overdrive.smooth.PacketBudget;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.DownloadingTerrainScreen;
import net.minecraft.client.gui.screen.Overlay;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MinecraftClient.class)
abstract class MinecraftClientTasksMixin {
    @Shadow
    public ClientWorld world;
    @Shadow
    public Screen currentScreen;
    @Shadow
    private Overlay overlay;

    /** See {@link PacketBudget}: the queued work of a frame, cut off when its share of the frame is used up. */
    @WrapOperation(method = "render(Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MinecraftClient;runTasks()V"))
    private void overdrive$budgetTasks(MinecraftClient client, Operation<Void> runAll) {
        // Only where a long frame is seen. On loading screens the same queue carries the loading itself, which
        // should get the whole thread.
        boolean playing = world != null && overlay == null && !(currentScreen instanceof DownloadingTerrainScreen);
        if (!playing || !PacketBudget.begin(System.nanoTime())) {
            runAll.call(client);
            PacketBudget.end(System.nanoTime(), false);
            return;
        }
        while (client.runTask()) {
            if (PacketBudget.spent(System.nanoTime())) {
                break;
            }
        }
        PacketBudget.end(System.nanoTime(), client.getTaskCount() > 0);
    }
}
