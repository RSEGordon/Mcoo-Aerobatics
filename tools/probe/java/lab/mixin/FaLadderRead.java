package lab.mixin;

import lab.FaPitchCheck;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "ru.octol1ttle.flightassistant.impl.display.AttitudeDisplay", remap = false)
abstract class FaLadderRead {
    @ModifyArg(method = "renderPitchBars", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/Mth;roundToward(II)I"), index = 0, require = 0)
    private int lab$readSelectedPitch(int pitch) {
        FaPitchCheck.ladderPitch = pitch;
        FaPitchCheck.frames++;
        return pitch;
    }
}
