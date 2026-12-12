package lab.mixin;

import lab.Probe;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(MouseHandler.class)
abstract class VirtualMouse implements Probe.MouseFeed {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;
    @Override public void lab$move(double dx, double dy) {
        accumulatedDX += dx;
        accumulatedDY += dy;
        ((MouseHandler)(Object)this).handleAccumulatedMovement();
    }
}
