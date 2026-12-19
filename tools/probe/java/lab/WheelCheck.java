package lab;

import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.VehicleAttitude;
import dev.mcoo.aerobatics.AerobaticsClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

final class WheelCheck {
    private static VehicleAttitude start;

    private static VehicleAttitude pose() {
        return FlyMeApi.currentVehicleAttitude().orElseThrow();
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        System.out.println("[LAB] " + label);
    }

    private static void measure(String label, int direction) {
        var end = pose();
        double distance = Math.hypot(end.x() - start.x(), end.z() - start.z());
        float turn = Mth.wrapDegrees(end.yaw() - start.yaw());
        boolean result = direction == 0 ? Math.abs(turn) < .05 && distance < .03
                : turn * direction > 1 && (label.startsWith("legacy") || distance > .2);
        check(end.instanceId().equals(start.instanceId()) && end.onGround() && result,
                label + " yaw=" + turn + " distance=" + distance);
        start = end;
    }

    static boolean step(Minecraft mc, int elapsed) throws ReflectiveOperationException {
        var prefs = Class.forName("dev.flymetothemcoo.adapter262.client.config.ClientSettings");
        var settings = prefs.getMethod("get").invoke(null);
        int t = elapsed - 42;
        var right = KeyMapping.get("key.flymetothemcoo.steer_right");
        var forward = KeyMapping.get("key.flymetothemcoo.pitch_down");
        var reverse = KeyMapping.get("key.flymetothemcoo.pitch_up");
        var keys = AerobaticsClient.bindings();
        switch (t) {
            case -42 -> {
                check(!AerobaticsClient.enabled() && (boolean) prefs.getMethod("wheelSteering").invoke(settings),
                        "Fly saved preference, aerobatics off");
                mc.player.connection.sendCommand("flymetothemcoo proxy def aerobatics:car");
            }
            case 0 -> {
                start = pose();
                check(start.definitionId().equals("aerobatics:car"), "in car");
                int id = mc.player.getVehicle().getId();
                var frame = FlyMeApi.getGroundWheelTelemetry(id,.5f).orElseThrow();
                check(frame.wheels().size()==4 && frame.wheels().stream().allMatch(w ->
                        w.grounded() && w.normalLoad()>0 && w.slipPower()==0), "stationary wheel contact " + frame.physicsTick());
                check(FlyMeApi.getGroundWheelTelemetry(id,.5f).orElseThrow()==frame, "wheel frame cache");
                check(FlyMeApi.getGroundWheelTelemetry(mc.player.getId(),0).isEmpty(), "unknown wheel proxy");
                right.setDown(true);
            }
            case 24 -> {
                measure("parked after join", 0);
                prefs.getMethod("setWheelSteering", boolean.class).invoke(settings, false);
            }
            case 40 -> start = pose();
            case 62 -> {
                measure("legacy parked car", 1);
                prefs.getMethod("setWheelSteering", boolean.class).invoke(settings, true);
            }
            case 75, 176, 261 -> start = pose();
            case 96 -> {
                measure("parked car", 0);
                forward.setDown(true);
            }
            case 127 -> {
                measure("forward car", 1);
                forward.setDown(false);
                reverse.setDown(true);
            }
            case 199 -> {
                measure("reversing car", -1);
                reverse.setDown(false);
                right.setDown(false);
                mc.player.connection.sendCommand("flymetothemcoo proxy def aerobatics:airplane");
            }
            case 240 -> {
                check(pose().definitionId().equals("aerobatics:airplane") && !AerobaticsClient.flying(),
                        "ordinary airplane");
                right.setDown(true);
            }
            case 281 -> {
                measure("parked airplane", 0);
                forward.setDown(true);
            }
            case 315 -> {
                measure("taxi airplane", 1);
                forward.setDown(false);
                right.setDown(false);
                AerobaticsClient.setEnabled(true);
                AerobaticsClient.changed();
                keys[5].setDown(true);
            }
            case 370 -> {
                start = pose();
                double speed = Math.hypot(start.velocityX(), start.velocityZ());
                check(speed < .001, "airplane braked to rest, speed=" + speed);
            }
            case 394 -> {
                check(AerobaticsClient.flying(), "aerobatics acquired");
                measure("parked aerobatics airplane", 0);
                keys[5].setDown(false);
                keys[0].setDown(true);
            }
            case 430 -> {
                measure("taxi aerobatics airplane", 1);
                keys[0].setDown(false);
                keys[4].setDown(true);
            }
            case 570 -> {
                check(AerobaticsClient.flying() && !pose().onGround(), "airborne after taxi");
                start = pose();
            }
            case 597 -> {
                check(Math.abs(Mth.wrapDegrees(pose().yaw() - start.yaw())) > 10, "airborne yaw restored");
                return true;
            }
        }
        if ((t >= 370 && t < 430 || t >= 570) && t % 2 == 0) AerobaticsClient.capture(50);
        return false;
    }
}
