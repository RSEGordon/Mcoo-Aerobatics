package lab.pad.mixin;

import dev.isxander.controlify.api.ControlifyApi;
import lab.pad.PadCheck;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Substitute only the device provider in the add-on. The Controlify registry remains genuine. */
@Mixin(value = dev.mcoo.aerobatics.integration.ControlifyCompat.class, remap = false)
abstract class SimulatedInput {
    @ModifyVariable(method = {"read", "readRoad", "readHeli"}, at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 3)
    private ControlifyApi lab$source(ControlifyApi actual) {
        return PadCheck.source(actual);
    }
}
