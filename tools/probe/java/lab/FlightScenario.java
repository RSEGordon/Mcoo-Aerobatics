package lab;

import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.VehicleAttitude;
import dev.mcoo.aerobatics.AerobaticsClient;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** Single-run client probe. Only in-game mappings of this isolated client are exercised. */
public final class FlightScenario {
    private static final String PROFILE = System.getProperty("lab.profile", "helicopter");
    private static final boolean PLANE = PROFILE.equals("airplane");
    private static final boolean SIMPLE = Set.of("quadcopter", "airship").contains(PROFILE);
    private static final int END = SIMPLE ? 48 : PLANE ? 420 : 792;
    private static final int BASELINE = 12;
    private static PrintWriter csv;
    private static KeyMapping freeLook, dismount;
    private static CameraType initialCamera;
    private static boolean initialEnabled, initialAssist;
    private static int mounted = -1;
    private static String lastState = "";
    private static double dx, dy;

    private FlightScenario() {}

    public static boolean step(Minecraft mc, int tick) {
        if (tick == 0) begin(mc);
        VehicleAttitude a = FlyMeApi.currentVehicleAttitude().orElse(null);
        if (mounted < 0 && a != null && a.localPlayerPiloting()
                && a.definitionId().equals("aerobatics:" + PROFILE)) {
            mounted = tick;
            System.out.println("[LAB] mounted " + a);
        }
        if (mounted < 0 && tick >= 240) {
            System.out.println("[LAB] FAILED: pilot telemetry timeout, passenger=" + mc.player.isPassenger());
            return finish(mc);
        }

        // Labels and requested controls describe the next sample. The pose is the latest
        // observation at this boundary, so recapture can be compared against release.
        int t = mounted < 0 ? -1 : tick - mounted - BASELINE;
        dx = dy = 0;
        String phase;
        if (t < 0) {
            phase = mounted < 0 ? "spawn" : "disabled";
        } else if (t < END) {
            if (t == 0) configure(true, !PLANE);
            if (SIMPLE) {
                phase = "unsupported";
                keys(false, false, false, t < 20, t < 20, false);
            } else {
                phase = PLANE ? airplane(mc, t) : rotor(mc, t);
            }
        } else {
            phase = exit(mc, t - END);
        }
        record(mc, tick, t, phase, a);
        return t >= END + 58 && finish(mc);
    }

    private static void begin(Minecraft mc) {
        if (!Set.of("airplane", "helicopter", "rotorcraft", "helicopter_wind",
                "rotorcraft_wind", "helicopter_nostrafe", "quadcopter", "airship").contains(PROFILE)) {
            throw new IllegalArgumentException("Unknown fixture " + PROFILE);
        }
        try {
            csv = new PrintWriter(Files.newBufferedWriter(Path.of("flight.csv"), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        csv.println("tick,elapsed,phase,profile,enabled,assist,axes,pilot,ground,x,y,z,vx,vy,vz,yaw,pitch,roll,"
                + "w,s,a,d,space,shift,dx,dy,freeLook,camera,upX,upY,upZ,forwardX,forwardY,forwardZ,status,assistStatus");
        initialCamera = mc.options.getCameraType();
        initialEnabled = AerobaticsClient.settings().enabled;
        initialAssist = AerobaticsClient.settings().assist;
        freeLook = KeyMapping.get("key.flymetothemcoo.free_look");
        dismount = KeyMapping.get("key.flymetothemcoo.dismount");
        configure(false, true);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.player.connection.sendCommand("flymetothemcoo proxy def aerobatics:" + PROFILE);
    }

    private static String rotor(Minecraft mc, int t) {
        // Same release, disturbance and heading-change timing as tools/simulation/HoverSimulation.
        boolean move = t >= 386 && t < 392;
        keys(move, false, move, false, t < 126 || move, false);
        if (t == 422) mouse(500, 0);
        if (t == 362 || t == 765) Probe.shot(mc);
        if (t < 126) return "climb";
        if (t < 386) return "capture";
        if (move) return "displace";
        if (t < 422) return "recapture";
        return "yawHold";
    }

    private static String airplane(Minecraft mc, int t) {
        // This fixture's nominal roll rate is 3 degrees/tick. A 181-tick hold passes
        // through one full turn and releases near inverted, with assistance still off.
        boolean nudge = t >= 366 && t < 372;
        keys(nudge, t >= 56 && t < 62, nudge, t >= 70 && t < 251, t < 70, false);
        if (t == 110) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        if (t == 150) mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        if (t == 192) mc.options.setCameraType(CameraType.FIRST_PERSON);
        if (t == 92 || t == 133 || t == 175 || t == 262 || t == 355) Probe.shot(mc);
        if (t >= 80 && t < 90) mouse(24, 0);
        if (t >= 130 && t < 140) mouse(-36, 0);
        if (freeLook != null) {
            freeLook.setDown(t >= 200 && t < 211);
            if (t == 205) mouse(80, -25);
        }
        if (t >= 220 && t < 225) mouse(24, 0);
        if (t == 270) configure(true, true);
        if (t < 70) return "takeoff";
        if (t < 251) return "continuousRoll";
        if (t < 270) return "manualHold";
        if (t < 366) return "autoLevel";
        return nudge ? "manualOverride" : "recover";
    }

    private static String exit(Minecraft mc, int t) {
        keys(false, false, false, false, false, false);
        if (t == 0) {
            if (PLANE || SIMPLE) configure(false, true);
            else mc.player.connection.sendCommand("flymetothemcoo fuel set 0");
        }
        if (t == 14) configure(true, true);
        if ((t == 22 || t == 27) && mc.player.isPassenger() && dismount != null && dismount.isDefault()) {
            KeyMapping.click(dismount.getDefaultKey());
        }
        if (t == 43) {
            System.out.println("[LAB] R dismount, passenger=" + mc.player.isPassenger());
            mc.player.connection.sendCommand("flymetothemcoo store @s");
        }
        if (t < 14) return PLANE || SIMPLE ? "disabledAgain" : "fuelEmpty";
        if (t < 22) return "beforeExit";
        return t < 43 ? "dismount" : "stored";
    }

    private static void configure(boolean enabled, boolean assist) {
        AerobaticsClient.settings().enabled = enabled;
        AerobaticsClient.settings().assist = assist;
        AerobaticsClient.changed();
    }

    private static void keys(boolean w, boolean s, boolean a, boolean d, boolean up, boolean down) {
        KeyMapping[] keys = AerobaticsClient.bindings();
        keys[0].setDown(w);
        keys[1].setDown(s);
        keys[2].setDown(a);
        keys[3].setDown(d);
        keys[4].setDown(up);
        keys[5].setDown(down);
    }

    private static void mouse(double x, double y) {
        dx = x;
        dy = y;
        Probe.mouse(x, y);
    }

    private static void record(Minecraft mc, int tick, int t, String phase, VehicleAttitude a) {
        var settings = AerobaticsClient.settings();
        var caps = FlyMeApi.currentControlCapabilities().orElse(null);
        var camera = mc.gameRenderer.mainCamera();
        var up = camera.upVector();
        var forward = camera.forwardVector();
        String status = AerobaticsClient.status(), assist = AerobaticsClient.assistStatus();
        csv.printf(Locale.ROOT, "%d,%d,%s,%s,%b,%b,%b,%b,", tick, t, phase, PROFILE,
                settings.enabled, settings.assist, caps != null && caps.independentAxes(),
                a != null && a.localPlayerPiloting());
        if (a != null) {
            csv.printf(Locale.ROOT, "%b,%.6f,%.6f,%.6f,%.7f,%.7f,%.7f,%.4f,%.4f,%.4f,",
                    a.onGround(), a.x(), a.y(), a.z(), a.velocityX(), a.velocityY(), a.velocityZ(),
                    a.yaw(), a.pitch(), a.roll());
        } else {
            csv.print(",,,,,,,,,,");
        }
        KeyMapping[] keys = AerobaticsClient.bindings();
        for (int i = 0; i < 6; i++) csv.print(keys[i].isDown() ? "1," : "0,");
        csv.printf(Locale.ROOT, "%.1f,%.1f,%b,%s,%.5f,%.5f,%.5f,%.5f,%.5f,%.5f,%s,%s%n",
                dx, dy, freeLook != null && freeLook.isDown(), mc.options.getCameraType(),
                up.x(), up.y(), up.z(), forward.x(), forward.y(), forward.z(), quote(status), quote(assist));
        String state = phase + " | " + status + " | " + assist;
        if (PLANE && t >= 70 && t < 400 && t % 5 == 0 && net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("flightassistant")) {
            try {
                var host = Class.forName("ru.octol1ttle.flightassistant.impl.computer.ComputerHost");
                var data = host.getMethod("getHudData").invoke(host.getField("INSTANCE").get(null));
                var matrices = Class.forName("ru.octol1ttle.flightassistant.api.util.RenderMatrices");
                Object ready = matrices.getMethod("getReady").invoke(matrices.getField("INSTANCE").get(null));
                Object roll = data.getClass().getMethod("getRoll").invoke(data);
                System.out.println("[LAB] FA t=" + t + " view=" + mc.options.getCameraType() + " ready=" + ready +
                        " roll=" + roll + " telemetry=" + (a == null ? null : a.roll()));
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException(error);
            }
        }
        if (!state.equals(lastState) || tick % 100 == 0) {
            System.out.println("[LAB] tick=" + tick + " elapsed=" + t + " " + state);
            lastState = state;
            csv.flush();
        }
    }

    private static String quote(String text) {
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    private static boolean finish(Minecraft mc) {
        csv.close();
        keys(false, false, false, false, false, false);
        if (freeLook != null) freeLook.setDown(false);
        mc.options.setCameraType(initialCamera);
        configure(initialEnabled, initialAssist);
        if (csv.checkError()) throw new IllegalStateException("Unable to write flight.csv");
        return true;
    }
}
