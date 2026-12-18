package dev.mcoo.aerobatics.mixin;

import dev.mcoo.aerobatics.AerobaticsClient;
import dev.mcoo.aerobatics.integration.FlightProvider;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(Camera.class)
abstract class CockpitCameraMixin {
    @Unique private String aerobatics$alignedVehicle;
    @Unique private float aerobatics$freeLookYawOffset;

    @Shadow protected abstract void setPosition(double x, double y, double z);

    @ModifyArgs(method = "alignWithEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;setRotation(FF)V"))
    private void aerobatics$alignCockpitBase(Args rotation) {
        Camera camera = (Camera) (Object) this;
        if (camera.isDetached() || camera.entity() != Minecraft.getInstance().player) {
            aerobatics$alignedVehicle = null;
            return;
        }
        var pose = AerobaticsClient.cameraAttitude();
        if (pose == null) {
            aerobatics$alignedVehicle = null;
            return;
        }
        float playerYaw = rotation.get(0);
        boolean looking = FlightProvider.freeLook() && !AerobaticsClient.spaceshipPiloting() && !AerobaticsClient.helicopter();
        if (!looking || !pose.instanceId().equals(aerobatics$alignedVehicle)) {
            aerobatics$freeLookYawOffset = Mth.wrapDegrees(pose.yaw() - playerYaw);
            aerobatics$alignedVehicle = pose.instanceId();
        }
        // Supply a level base before Fly applies the airframe's pitch and bank.
        rotation.set(0, looking ? playerYaw + aerobatics$freeLookYawOffset : pose.yaw());
        rotation.set(1, 0f);
    }

    @Inject(method = "alignWithEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F"))
    private void aerobatics$centerThirdPerson(float partialTick, CallbackInfo callback) {
        Camera camera = (Camera) (Object) this;
        Minecraft client = Minecraft.getInstance();
        if (!camera.isDetached() || client.player == null || camera.entity() != client.player) return;
        var vehicle = client.player.getVehicle();
        var pose = AerobaticsClient.cameraAttitude();
        if (vehicle == null || pose == null) return;

        // The proxy's box stays upright, but the rendered center rolls with the hull.
        var localCenter = vehicle.getBoundingBox().getCenter().subtract(vehicle.position());
        var center = new Vector3f((float) localCenter.x, (float) localCenter.y, (float) localCenter.z)
                .rotateZ(pose.roll() * Mth.DEG_TO_RAD)
                .rotateX(pose.pitch() * Mth.DEG_TO_RAD)
                .rotateY(-pose.yaw() * Mth.DEG_TO_RAD);
        setPosition(pose.x() + center.x, pose.y() + center.y, pose.z() + center.z);
    }
}
