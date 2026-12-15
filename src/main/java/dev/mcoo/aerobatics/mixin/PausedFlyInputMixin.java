package dev.mcoo.aerobatics.mixin;

import dev.mcoo.aerobatics.AerobaticsClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.flymetothemcoo.adapter262.client.input.VehicleInputSender", remap = false)
abstract class PausedFlyInputMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, require = 0)
    private static void aerobatics$holdCameraWhileServerPaused(Minecraft client, CallbackInfo callback) {
        if (AerobaticsClient.freezesCameraInPausedGame(client)) callback.cancel();
    }
}
