package dev.mcoo.aerobatics.mixin;

import dev.mcoo.aerobatics.AerobaticsClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = {"dev.flymetothemcoo.adapter262.client.state.ClientProxyStateRegistry",
        "dev.flymetothemcoo.adapter262.client.state.ClientProxyTickSupport"}, remap = false)
abstract class PausedFlyTelemetryMixin {
    @Inject(method = "tickClient", at = @At("HEAD"), cancellable = true, require = 0)
    private static void aerobatics$holdPoseWhileServerPaused(Minecraft client, CallbackInfo callback) {
        // The integrated server sends no pose updates while the game is paused.
        if (AerobaticsClient.freezesCameraInPausedGame(client)) callback.cancel();
    }
}
