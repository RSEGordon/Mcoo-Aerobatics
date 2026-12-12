// Standalone validation against Fly's unmodified Java solver. Never compiled into the mod.
import dev.flymetothemcoo.api.*;
import dev.flymetothemcoo.core.VehicleInput;
import dev.flymetothemcoo.core.ia.AfterburnerConfig;
import dev.flymetothemcoo.core.ia.VehicleProperties;
import dev.flymetothemcoo.core.physics.AirPhysicsSolver;
import dev.flymetothemcoo.core.physics.VehiclePhysicsInput;
import dev.mcoo.aerobatics.control.FlightController;
import dev.mcoo.aerobatics.control.FlightController.Input;
import java.util.*;

/** Start on the ground, climb manually, release, displace, release again, then yaw in place.
 * The controller sees a 10 Hz held sample delayed by one more tick. The process under test
 * only sees public API records. The plant is linked exclusively in this separate harness. */
public final class HoverSimulation {
    private static final int RELEASE = 126, MOVE = 386, RECAPTURE = MOVE + 6, END = RECAPTURE + 400;

    public static void main(String[] args) {
        boolean verbose = Arrays.asList(args).contains("verbose");
        System.out.println("profile,wind,strafe,firstHoverTicks,recaptureTicks,maxError,tailMaxError,tailMaxAbsVy,final");
        for (String profile : List.of("HELICOPTER", "ROTORCRAFT")) {
            for (float wind : new float[] {0, 0.025f})
                run(profile, wind, 0.04f, verbose);
        }
        run("HELICOPTER", 0f, 0, verbose);
        if (Arrays.asList(args).contains("--sweep")) checkStarts();
    }

    private static AirPhysicsSolver plant(String profile, float wind, float strafe, float vertical, int ceiling) {
        var props = new VehicleProperties(null).withOverrides(Map.of(
                "pitchSpeed", 2f, "yawSpeed", 2f, "rollFactor", 30f, "engineSpeed", 0.04f,
                "verticalSpeed", vertical, "wind", wind, "helicopterStrafeSpeed", strafe));
        return new AirPhysicsSolver(props, profile, 1000, 0, true, 100, 1, ceiling,
                0, 64, 0, 0, 0, 1000, 100, AfterburnerConfig.DISABLED, 100);
    }

    /** Cold starts with and without sufficient pilot pre-spin. The solver's engine
     * target is inspected by the test only and is never supplied to the controller. */
    private static void checkStarts() {
        int trials = 0;
        for (String profile : List.of("ROTORCRAFT", "HELICOPTER")) {
            var caps = new FlightControlCapabilities("test", profile, true, 2, 2, 3, 48, 48, false);
            var params = new VehicleFlightParams("test", profile, profile,
                    0.04f, 2, 2, 0, 0, 30, 1, 64, Double.NaN);
            for (float vertical : new float[] {0, 0.001f, 0.035f, 0.07f, 0.2f}) {
                for (int length = 1; length <= 130; length++) {
                    trials++;
                    var s = plant(profile, 0, 0.04f, vertical, 1000);
                    var controller = new FlightController();
                    var seen = snapshot(s, profile);
                    for (int t = 0; t < 350; t++) {
                        if ((t & 1) == 0) seen = snapshot(s, profile);
                        var stick = new Input(t < length ? 1 : 0, 0, 0, 0, false);
                        var f = controller.sample(seen, caps, params, stick, true, 0.15, 0.16, 0.45, 0);
                        if (f.status().equals("CAPTURE")) {
                            if (s.engineTarget() < 1)
                                throw new AssertionError("premature capture: " + profile + " " + vertical + " " + length);
                            break;
                        }
                        var axes = VehicleInput.axes(t, f.throttle(), f.yaw(), f.pitch(), f.roll(), false);
                        s.step(new VehiclePhysicsInput(axes, true, false, 64, false));
                    }
                }
            }
        }
        System.err.println(trials + " cold starts checked, no capture below full engine target");
    }

    private static void run(String profile, float wind, float strafe, boolean verbose) {
        var aircraft = plant(profile, wind, strafe, 0.035f, 300);
        var caps = new FlightControlCapabilities("test", profile, true, 2, 2, 3, 48, 48, false);
        var params = new VehicleFlightParams("test", profile, profile,
                0.04f, 2, 2, 0, 0, 30, 1, 64, Double.NaN);
        var controller = new FlightController();
        var seen = snapshot(aircraft, profile);
        var pending = seen;
        FlightSimContext target = null;
        int first = -1, second = -1;
        double peak = 0, tail = 0, speed = 0;
        String status = "";
        for (int tick = 0; tick < END; tick++) {
            if (tick % 2 == 0) pending = snapshot(aircraft, profile);
            else seen = pending;
            boolean move = tick >= MOVE && tick < RECAPTURE;
            if (tick == RECAPTURE) target = seen;
            var stick = new Input(tick < RELEASE || move ? 1 : 0,
                    move ? 1 : 0, move ? -1 : 0, tick == RECAPTURE + 30 ? 500 : 0, false);
            var frame = controller.sample(seen, caps, params, stick, true, 0.15, 0.16, 0.45, 0);
            if (tick < RELEASE && frame.throttle() != 1)
                throw new AssertionError("manual collective overridden");
            var axes = VehicleInput.axes(tick, frame.throttle(), frame.yaw(), frame.pitch(), frame.roll(), false);
            aircraft.step(new VehiclePhysicsInput(axes, true, false, 64, false));
            if (verbose && (!status.equals(frame.status()) || tick % 20 == 0)) {
                System.err.printf(Locale.ROOT, "%3d %s %.3f y %.3f vy %.4f x %.3f z %.3f t %.2f p %.2f r %.2f%n",
                        tick, frame.status(), aircraft.enginePower(), aircraft.y(), aircraft.vy(),
                        aircraft.x(), aircraft.z(), frame.throttle(), aircraft.pitch(), aircraft.roll());
            }
            status = frame.status();
            if (status.equals("HOVER")) {
                if (first < 0 && tick < MOVE) first = tick - RELEASE;
                if (second < 0 && tick >= RECAPTURE) second = tick - RECAPTURE;
            }
            if (target != null) {
                double error = Math.hypot(Math.hypot(aircraft.x() - target.x(), aircraft.z() - target.z()),
                        aircraft.y() - target.y());
                peak = Math.max(peak, error);
                if (tick >= END - 100) {
                    tail = Math.max(tail, error);
                    speed = Math.max(speed, Math.abs(aircraft.vy()));
                }
            }
        }
        System.out.printf(Locale.ROOT, "%s,%.3f,%.2f,%d,%d,%.4f,%.4f,%.6f,%s%n",
                profile, wind, strafe, first, second, peak, tail, speed, status);
        if (strafe > 0 && (first < 0 || second < 0 || tail > 0.35 || speed > 0.012 || !status.equals("HOVER")))
            throw new AssertionError("expected convergence");
        if (strafe == 0 && !status.equals("LIMIT"))
            throw new AssertionError("expected degraded assistance without lateral authority");
    }

    private static FlightSimContext snapshot(AirPhysicsSolver s, String profile) {
        return new FlightSimContext(profile, "test", s.x(), s.y(), s.z(), s.vx(), s.vy(), s.vz(),
                s.yaw(), s.pitch(), s.roll(), s.fuel(), s.maxFuel(), s.health(), s.maxHealth(),
                s.onGround(), 0, false);
    }
}
