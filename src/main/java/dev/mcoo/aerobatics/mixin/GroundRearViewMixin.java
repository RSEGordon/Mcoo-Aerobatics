package dev.mcoo.aerobatics.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.mcoo.aerobatics.AerobaticsClient;
import dev.mcoo.aerobatics.integration.GroundProvider;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Apply after interpolation so releasing RB immediately reveals the live stick angle. */
@Pseudo
@Mixin(targets = "dev.flymetothemcoo.adapter262.client.compat.McooFlightSimCompat", remap = false)
abstract class GroundRearViewMixin {
    @ModifyReturnValue(method = "groundYawOffset(F)F", at = @At("RETURN"), require = 0)
    private static float aerobatics$rearYaw(float yaw) {
        if (!AerobaticsClient.groundAvailable() || !GroundProvider.rearView()) return yaw;
        return Minecraft.getInstance().options.getCameraType().isMirrored() ? 0f : 180f;
    }

    @ModifyReturnValue(method = "groundLookPitch(F)F", at = @At("RETURN"), require = 0)
    private static float aerobatics$rearPitch(float pitch) {
        return AerobaticsClient.groundAvailable() && GroundProvider.rearView() ? 0f : pitch;
    }
}
