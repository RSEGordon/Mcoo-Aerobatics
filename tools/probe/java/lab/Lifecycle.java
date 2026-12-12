package lab;

import com.mojang.blaze3d.platform.InputConstants;
import dev.flymetothemcoo.api.*;
import dev.mcoo.aerobatics.AerobaticsClient;
import dev.mcoo.aerobatics.ui.AerobaticsScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

final class Lifecycle implements IndependentFlightSimControlProvider {
    private static boolean claim;
    private static int samples, losses;
    private static String first;
    private static double clearDistance, wallDistance;
    private static final InputConstants.Key TOGGLE = InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_F8);

    public boolean isActive(FlightSimContext ctx) { return claim; }
    public boolean sample(FlightSimContext ctx, VehicleInputSink sink) {
        samples++;
        sink.set(0, 0, 0, false);
        return true;
    }
    public void onControlLost() { losses++; }

    private static void check(String label, boolean condition) {
        System.out.println("[LAB] " + label + "=" + condition + " status=" + AerobaticsClient.status());
        if (!condition) throw new AssertionError(label);
    }
    private static void spawn(Minecraft mc, String name) {
        mc.player.connection.sendCommand("flymetothemcoo proxy def aerobatics:" + name);
    }
    private static String id() { return FlyMeApi.currentVehicleAttitude().orElseThrow().instanceId(); }
    private static double distance(Minecraft mc) {
        var position = mc.gameRenderer.mainCamera().position();
        var pose = FlyMeApi.currentVehicleAttitude().orElseThrow();
        return Math.hypot(position.x() - pose.x(), position.z() - pose.z());
    }
    static boolean step(Minecraft mc, int t) {
        switch (t) {
            case 0 -> {
                check("default off", !AerobaticsClient.settings().enabled);
                AerobaticsClient.bindings()[6].setKey(TOGGLE);
                KeyMapping.resetMapping();
                spawn(mc,"helicopter");
            }
            case 25 -> {
                first = id();
                check("native mouse", !AerobaticsClient.capture(0));
                KeyMapping.click(TOGGLE);
            }
            case 34 -> {
                check("toggle", AerobaticsClient.capture(0));
                AerobaticsScreen.open();
            }
            case 47 -> { check("GUI release", !AerobaticsClient.capture(400)); Probe.shot(mc); }
            case 53 -> mc.gui.setScreen(null);
            case 63 -> { check("GUI restored", AerobaticsClient.capture(0)); Probe.focus=false; }
            case 68 -> check("inactive window", !AerobaticsClient.capture(300));
            case 73 -> { Probe.focus=true; mc.mouseHandler.grabMouse(); }
            case 82 -> { check("focus restored", AerobaticsClient.capture(0)); claim=true; }
            case 87 -> { check("arbitration", samples > 0 && !AerobaticsClient.capture(0)); claim=false; }
            case 95 -> {
                check("arbitration restored", losses==1 && AerobaticsClient.capture(0));
                KeyMapping.get("key.flymetothemcoo.free_look").setDown(true);
            }
            case 100 -> {
                check("free look", !AerobaticsClient.capture(500));
                KeyMapping.get("key.flymetothemcoo.free_look").setDown(false);
            }
            case 110 -> {
                check("free look restored", AerobaticsClient.capture(0));
                mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            }
            case 120 -> {
                clearDistance = distance(mc);
                mc.player.connection.sendCommand("fill ~-3 ~-1 ~-3 ~3 ~4 ~-3 minecraft:stone");
            }
            case 134 -> {
                wallDistance = distance(mc);
                mc.player.connection.sendCommand("fill ~-3 ~-1 ~-3 ~3 ~4 ~-3 minecraft:air");
            }
            case 148 -> {
                double restored = distance(mc);
                System.out.println("[LAB] camera clear/wall/restored " + clearDistance + "/" + wallDistance + "/" + restored);
                check("wall collision", clearDistance > 3 && wallDistance < clearDistance - .5 &&
                        Math.abs(restored-clearDistance) < .15);
                mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                spawn(mc,"rotorcraft");
            }
            case 178 -> {
                check("fresh instance", !id().equals(first) && AerobaticsClient.capture(0));
                spawn(mc,"quadcopter");
            }
            case 210 -> {
                check("quadcopter passthrough", mc.player.isPassenger() && !AerobaticsClient.capture(0));
                spawn(mc,"airship");
            }
            case 242 -> {
                check("airship passthrough", mc.player.isPassenger() && !AerobaticsClient.capture(0));
                spawn(mc,"airplane");
            }
            case 277 -> {
                check("plane reacquired", AerobaticsClient.capture(0));
                KeyMapping.click(TOGGLE);
            }
            case 284 -> {
                check("hotkey release", !AerobaticsClient.capture(0));
                KeyMapping.click(TOGGLE);
            }
            case 296 -> {
                check("restored before disconnect", AerobaticsClient.capture(0));
                mc.disconnect(new net.minecraft.client.gui.screens.TitleScreen(),false);
                check("disconnect",!AerobaticsClient.capture(0));
                return true;
            }
        }
        return false;
    }
}
