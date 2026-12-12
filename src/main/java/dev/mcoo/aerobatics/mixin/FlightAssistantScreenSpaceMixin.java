package dev.mcoo.aerobatics.mixin;

import dev.mcoo.aerobatics.integration.FlightAssistantView;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep FA's pitch guide rays aligned to the same view yaw as its projection matrix. */
@Pseudo
@Mixin(targets = "ru.octol1ttle.flightassistant.api.util.ScreenSpace", remap = false)
abstract class FlightAssistantScreenSpaceMixin {
    @Inject(method = "getYRot(Lnet/minecraft/client/Camera;)F", at = @At("HEAD"), cancellable = true, require = 0)
    private void aerobatics$guideYaw(Camera camera, CallbackInfoReturnable<Float> info) {
        if (FlightAssistantView.applies(camera)) info.setReturnValue(FlightAssistantView.yaw(camera));
    }
}
