package lab.mixin;

import lab.Probe;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
abstract class Hidden {
    @Redirect(method="<init>",at=@At(value="INVOKE",target="Lorg/lwjgl/glfw/GLFW;glfwShowWindow(J)V"))
    private void lab$keepHidden(long window) {
        if (GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_VISIBLE) != 0) {
            throw new IllegalStateException("Expected invisible test window");
        }
        System.out.println("[LAB] GLFW_VISIBLE=0, show suppressed");
    }

    @Inject(method="isWindowActive",at=@At("HEAD"),cancellable=true)
    private void lab$focus(CallbackInfoReturnable<Boolean> r) {
        r.setReturnValue(Probe.focus);
    }
}
