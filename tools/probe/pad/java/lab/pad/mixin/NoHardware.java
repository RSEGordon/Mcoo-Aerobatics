package lab.pad.mixin;

import java.nio.file.Files;
import java.nio.file.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Only the sandbox probe has this mixin. Stop before loading SDL or discovering any devices. */
@Mixin(value = dev.isxander.controlify.impl.controllermanager.ControllerCoordinator.class, remap = false)
abstract class NoHardware {
    @Inject(method = "initialize()Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void lab$disableDevices(CallbackInfoReturnable<Boolean> result) {
        if (!Files.isRegularFile(Path.of(".aero-test-only"))) {
            throw new IllegalStateException("Hardware-isolated probe requires its own game directory");
        }
        System.setProperty("lab.pad.noHardware", "true");
        System.out.println("[PAD] device backend disabled before SDL initialization");
        result.setReturnValue(false);
    }
}
