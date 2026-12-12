package dev.mcoo.aerobatics.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.mcoo.aerobatics.integration.FlightAssistantView;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Select ticks around the same pitch used in FA's no-roll projection. */
@Pseudo
@Mixin(targets = "ru.octol1ttle.flightassistant.impl.display.AttitudeDisplay", remap = false)
abstract class FlightAssistantPitchBarsMixin {
    @ModifyExpressionValue(method = "renderPitchBars", at = @At(value = "INVOKE",
            target = "Lru/octol1ttle/flightassistant/impl/computer/data/AirDataComputer;getPitch()F"), require = 0)
    private float aerobatics$ladderPitch(float playerPitch) {
        var camera = Minecraft.getInstance().gameRenderer.mainCamera();
        return FlightAssistantView.applies(camera) ? -FlightAssistantView.pitchDown(camera) : playerPitch;
    }
}
