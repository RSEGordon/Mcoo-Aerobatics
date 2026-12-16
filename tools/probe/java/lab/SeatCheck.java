package lab;

import dev.flymetothemcoo.api.FlyMeApi;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;

final class SeatCheck {
    private static float heading;
    private static double x, z;

    static boolean step(Minecraft mc, int tick, boolean burnout) throws ReflectiveOperationException {
        var player = mc.player;
        if (tick == 0) {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            player.connection.sendCommand("flymetothemcoo proxy def ford_mustang_65_race:mustang_65_race");
        }
        if (tick < 60) return false;
        var pose = FlyMeApi.currentVehicleAttitude().orElseThrow();
        if (tick == 60) {
            heading = pose.yaw();
            x = pose.x() - 1.6667 * Math.sin(Math.toRadians(heading));
            z = pose.z() + 1.6667 * Math.cos(Math.toRadians(heading));
            System.out.println("[LAB] proxy=" + player.getVehicle().getClass() + " riderY="
                    + (player.getY() - pose.y()) + " attachment=" + player.getVehicleAttachmentPoint(player.getVehicle()));
            player.setYRot(heading + 90);
            player.setXRot(4);
        }
        if (tick == 81 || tick == 106) {
            var render = (HumanoidRenderState) mc.getEntityRenderDispatcher().extractEntity(player, 1f);
            System.out.println("[LAB] seated=" + render.isPassenger + " body=" + render.bodyRot
                    + " car=" + pose.yaw() + " head=" + render.yRot + " pitch=" + render.xRot
                    + " scale=" + render.scale + " renderY=" + (render.y - pose.y()));
            Probe.shot(mc);
        }
        if (tick == 85) player.setYRot(heading + 160);
        if (!burnout) return tick >= 111;
        if (tick == 113) {
            KeyMapping.get("key.flymetothemcoo.throttle_up").setDown(true);
            KeyMapping.get("key.flymetothemcoo.throttle_down").setDown(true);
        }
        if (tick == 136) {
            if (Math.abs(Mth.wrapDegrees(pose.yaw() - heading)) > .01) throw new AssertionError("straight burnout");
            KeyMapping.get("key.flymetothemcoo.steer_right").setDown(true);
        }
        if (tick == 166) {
            double yaw = Math.toRadians(pose.yaw());
            double error = Math.hypot(pose.x() - 1.6667 * Math.sin(yaw) - x,
                    pose.z() + 1.6667 * Math.cos(yaw) - z);
            var status = ((java.util.Optional<?>) FlyMeApi.class.getMethod("currentGroundStatus").invoke(null)).orElseThrow();
            float angle = (float) status.getClass().getMethod("wheelSteerDeg").invoke(status);
            float rotation = Mth.wrapDegrees(pose.yaw() - heading);
            System.out.println("[LAB] burnout turn=" + rotation + " pivot error=" + error + " lock=" + angle);
            if (rotation < 60 || error > .06 || Math.abs(angle) < 39) throw new AssertionError("burnout pivot");
            KeyMapping.get("key.flymetothemcoo.steer_right").setDown(false);
        }
        if (tick == 180) KeyMapping.get("key.flymetothemcoo.throttle_down").setDown(false);
        if (tick < 197) return false;
        double speed = Math.hypot(pose.velocityX(), pose.velocityZ()) * 20;
        System.out.println("[LAB] launch m/s=" + speed);
        if (speed < 12) throw new AssertionError("launch");
        return true;
    }
}
