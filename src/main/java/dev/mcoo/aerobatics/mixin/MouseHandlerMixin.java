package dev.mcoo.aerobatics.mixin;

import dev.mcoo.aerobatics.AerobaticsClient;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
abstract class MouseHandlerMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    // The caller clears both accumulators after turnPlayer. Pitch-locked free look is horizontal.
    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void aerobatics$turn(double elapsed, CallbackInfo callback) {
        if (AerobaticsClient.capture(accumulatedDX, accumulatedDY)) {
            callback.cancel();
        } else if (accumulatedDY != 0 && AerobaticsClient.fixedPitchCamera()) {
            accumulatedDY = 0;
        }
    }
}
