package lab.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InputConstants.class)
abstract class NoCursor {
    @Inject(method="grabOrReleaseMouse",at=@At("HEAD"),cancellable=true)
    private static void lab$noCursor(CallbackInfo ci) { ci.cancel(); }
}
