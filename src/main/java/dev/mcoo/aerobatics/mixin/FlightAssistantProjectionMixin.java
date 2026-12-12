package dev.mcoo.aerobatics.mixin;

import dev.mcoo.aerobatics.integration.FlightAssistantView;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** FA 3.2.0 rebuilds the ladder's no-roll projection from these two source angles. */
@Pseudo
@Mixin(targets = "ru.octol1ttle.flightassistant.FlightAssistantKt", remap = false)
abstract class FlightAssistantProjectionMixin {
    @Inject(method = "getXRot(Lnet/minecraft/client/Camera;)F", at = @At("HEAD"), cancellable = true, require = 0)
    private static void aerobatics$projectPitch(Camera camera, CallbackInfoReturnable<Float> info) {
        if (FlightAssistantView.applies(camera)) info.setReturnValue(FlightAssistantView.pitchDown(camera));
    }

    @Inject(method = "getYRot(Lnet/minecraft/client/Camera;)F", at = @At("HEAD"), cancellable = true, require = 0)
    private static void aerobatics$projectYaw(Camera camera, CallbackInfoReturnable<Float> info) {
        if (FlightAssistantView.applies(camera)) info.setReturnValue(FlightAssistantView.yaw(camera));
    }
}
