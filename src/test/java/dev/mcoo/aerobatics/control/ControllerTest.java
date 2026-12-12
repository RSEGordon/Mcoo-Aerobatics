package dev.mcoo.aerobatics.control;

import dev.flymetothemcoo.api.FlightControlCapabilities;
import dev.flymetothemcoo.api.FlightSimContext;
import dev.flymetothemcoo.api.VehicleFlightParams;
import dev.mcoo.aerobatics.control.FlightController.Frame;
import dev.mcoo.aerobatics.control.FlightController.Input;

/** Pure public-API checks. No Fabric client, test engine or assertions flag needed. */
public final class ControllerTest {
    private static final Input IDLE = new Input(0, 0, 0, 0, false);
    private static final FlightControlCapabilities PLANE = caps("AIRPLANE", true);
    private static final FlightControlCapabilities HELI = caps("HELICOPTER", true);
    private static final FlightControlCapabilities GYRO = caps("ROTORCRAFT", true);
    private static int scenarios;

    public static void main(String[] args) {
        supportedProfiles();
        manualAndBounds();
        keyPairs();
        headingAcrossNorth();
        headingReversal();
        stoppedMouseDropsHeading();
        mousePitch();
        delayedHeading();
        resetAndFreeLook();
        trimAndInversion();
        gradualRecovery();
        rotorSafety();
        hoverHeadingAndRecapture();
        lostAuthority();
        System.out.println("ControllerTest: " + scenarios + " scenarios passed");
    }

    private static void supportedProfiles() {
        check(FlightController.supports(PLANE) && FlightController.supports(HELI)
                && FlightController.supports(GYRO), "expected all three profiles");
        for (String profile : new String[] {"AIRSHIP", "QUADCOPTER", "GROUND", "SPACECRAFT", null})
            check(!FlightController.supports(caps(profile, true)), "unsupported " + profile);
        check(!FlightController.supports(null) && !FlightController.supports(caps("AIRPLANE", false)),
                "no session or old protocol");
        for (float rate : new float[] {0, -1, Float.NaN, Float.POSITIVE_INFINITY})
            check(!FlightController.supports(new FlightControlCapabilities("id", "AIRPLANE", true,
                    1, rate, 2, 75, 180, true)), "invalid rate");
        scenarios++;
    }

    private static void manualAndBounds() {
        var controller = new FlightController();
        var banked = attitude(2, 15, 68);
        var manual = sample(controller, banked, PLANE, new Input(-1, 1, -1, 0, false), false);
        check(manual.throttle() == -1 && manual.pitch() == 1 && manual.roll() == -1
                && manual.yaw() == 0 && manual.status().equals("MANUAL"), "manual axes");
        var released = sample(controller, banked, PLANE, IDLE, false);
        check(released.pitch() == 0 && released.roll() == 0, "no automatic attitude in manual");
        var invalid = controller.sample(banked, PLANE, null,
                new Input(Float.NaN, Float.POSITIVE_INFINITY, -2, Double.NaN, false),
                false, Double.NaN, 0, 1, Double.NaN);
        check(invalid.throttle() == 0 && invalid.pitch() == 0 && invalid.roll() == -1
                && invalid.yaw() == 0, "finite frames");
        scenarios++;
    }

    private static void keyPairs() {
        var positive = Input.keys(true, false, true, false, false, true, 0, false);
        check(positive.throttle() == 1 && positive.pitch() == 1 && positive.roll() == 1, "Space/W/D");
        var negative = Input.keys(false, true, false, true, true, false, 0, false);
        check(negative.throttle() == -1 && negative.pitch() == -1 && negative.roll() == -1, "Shift/S/A");
        var both = Input.keys(true, true, true, true, true, true, 0, false);
        for (var caps : new FlightControlCapabilities[] {PLANE, HELI, GYRO}) {
            var controller = new FlightController();
            if (caps != PLANE) capture(controller, caps);
            var frame = sample(controller, attitude(0, 8, -6), caps, both, true);
            check(frame.pitch() == 0 && frame.roll() == 0 && frame.throttle() == 0,
                    "paired keys cancel even during assistance");
        }
        scenarios++;
    }

    private static void headingAcrossNorth() {
        var controller = new FlightController();
        float yaw = 178, sent = 0, previous = 0;
        // Every second sample repeats even though the simulated aircraft keeps moving.
        for (int tick = 0; tick < 100; tick++) {
            if ((tick & 1) == 0) sent = yaw;
            var frame = sample(controller, attitude(sent, 0, 0), PLANE,
                    new Input(0, 0, 0, tick == 0 ? 100 : 0, false), false);
            if (tick < 4) check(frame.yaw() > 0, "shortest heading and continued tracking");
            check(Math.abs(frame.yaw() - previous) < 0.221 && Math.abs(frame.yaw()) <= 1,
                    "yaw rate and acceleration bounds");
            previous = frame.yaw();
            yaw = (float) FlightController.wrap(yaw + PLANE.yawRate() * frame.yaw());
        }
        double turn = FlightController.wrap(yaw - 178);
        check(turn > 5 && turn < 15 && Math.abs(previous) < 0.001,
                "crossed the seam, dropped residual heading and stopped");
        scenarios++;
    }

    private static void headingReversal() {
        var controller = new FlightController();
        float previous = 0;
        for (int tick = 0; tick < 15; tick++) {
            float output = sample(controller, attitude(0, 0, 0), PLANE,
                    new Input(0, 0, 0, tick == 0 ? 450 : tick == 5 ? -900 : 0, false), false).yaw();
            check(Math.abs(output - previous) <= 0.221, "smooth reversal");
            if (tick == 5) check(output > 0, "no step reversal");
            previous = output;
        }
        check(previous < -0.5, "reversed heading");
        scenarios++;
    }

    private static void delayedHeading() {
        for (double response : new double[]{0.05, 0.16, 0.30}) {
            for (double damping : new double[]{0.1, 0.45, 0.85}) {
                var controller = new FlightController();
                float[] yaw = new float[401];
                for (int tick = 0; tick < 400; tick++) {
                    // 10 Hz telemetry with five additional ticks of delay.
                    int delayed = Math.max(0, (tick & ~1) - 5);
                    var command = new Input(0, 0, 0, tick == 0 ? 600 : 0, false);
                    var f = controller.sample(attitude(yaw[delayed], 0, 0), PLANE, null, command,
                            false, 0.15, response, damping, 0);
                    yaw[tick + 1] = yaw[tick] + PLANE.yawRate() * f.yaw();
                    if (tick > 320) check(Math.abs(yaw[tick] - yaw[320]) < 0.1
                            && yaw[tick] > 10 && yaw[tick] < 90, "delayed yaw stability");
                }
            }
        }
        scenarios++;
    }

    private static void stoppedMouseDropsHeading() {
        for (boolean body : new boolean[]{false, true}) {
            var controller = new MouseAxisController();
            float last = 0;
            for (int tick = 0; tick < 150; tick++) {
                double delta = tick < 6 ? 400 : 0;
                last = body ? controller.sampleBody(2, delta, false, .15, .16, .45)
                        : controller.sample(0, 2, delta, false, .15, .16, .45);
                check(last >= 0 && last <= 1, "release never sends a reversal");
                if (tick == 5) check(last > 0.6, "accumulated motion steers the nose");
            }
            check(Math.abs(last) < .001, "no lingering turn even when the reported heading never changed");
        }
        scenarios++;
    }

    private static void mousePitch() {
        var controller = new FlightController();
        var body = new FlightControlCapabilities("id", "AIRPLANE", true, 2, 2, 3, 180, 180, true);
        var air = attitude(0, 98, 0);
        Frame moving = controller.sample(air, body, null, IDLE, -120, true, .15, .16, .45, 0);
        check(moving.pitch() < 0 && moving.roll() == 0 && moving.status().equals("MANUAL"),
                "upward mouse drives local pitch past vertical and pauses leveling");

        var keyboard = Input.keys(false, false, true, false, false, false, 0, false);
        Frame override = controller.sample(air, body, null, keyboard, -300, false, .15, .16, .45, 0);
        check(override.pitch() == 1 && sample(controller, air, body, IDLE, false).pitch() == 0,
                "idle mouse cannot replay a gesture after explicit pitch input");

        var parked = motion(0, 64, 0, 0, 0, 0, 0, true, 10, 20);
        check(controller.sample(parked, body, null, IDLE, 120, false, .15, .16, .45, 0).pitch() == 0
                        && sample(controller, air, body, IDLE, false).pitch() == 0,
                "mouse pitch cannot trigger taxi or carry over on takeoff");
        for (var caps : new FlightControlCapabilities[]{HELI, GYRO}) {
            Frame rotor = controller.sample(air, caps, null, IDLE, 120, false, .15, .16, .45, 0);
            check(rotor.pitch() > 0, "downward mouse controls " + caps.flightProfile());
            var observing = new Input(0, 0, 0, 0, true);
            check(controller.sample(air, caps, null, observing, -120, false, .15, .16, .45, 0).pitch() == 0
                            && sample(controller, air, caps, IDLE, false).pitch() == 0,
                    "free look discards mouse pitch");
        }
        scenarios++;
    }

    private static void resetAndFreeLook() {
        var controller = new FlightController();
        var mouse = new Input(0, 0, 0, 300, false);
        sample(controller, attitude(0, 0, 0), PLANE, mouse, true);
        var free = sample(controller, attitude(25, 0, 0), PLANE, new Input(0, 0, 0, 900, true), true);
        check(free.yaw() == 0 && sample(controller, attitude(90, 0, 0), PLANE, IDLE, true).yaw() == 0,
                "free look and re-anchor");
        sample(controller, attitude(90, 0, 0), PLANE, mouse, true);
        controller.reset();
        check(sample(controller, attitude(-30, 0, 0), PLANE, IDLE, true).yaw() == 0,
                "new session forgot heading");
        sample(controller, attitude(90, 0, 0), PLANE, mouse, true);
        check(sample(controller, attitude(-40, 0, 0), HELI, IDLE, true).yaw() == 0,
                "profile change forgot heading");
        scenarios++;
    }

    private static void trimAndInversion() {
        var controller = new FlightController();
        var oneAxis = sample(controller, attitude(0, 35, 95), PLANE, new Input(1, 1, 0, 0, false), true);
        check(oneAxis.throttle() == 1 && oneAxis.pitch() == 1 && oneAxis.roll() < 0,
                "pitch override, independent roll");
        var otherAxis = sample(controller, attitude(0, 35, 95), PLANE, new Input(-1, 0, 1, 0, false), true);
        check(otherAxis.throttle() == -1 && otherAxis.pitch() < 0 && otherAxis.roll() == 1,
                "roll override, independent pitch");
        float a = sample(controller, attitude(0, 0, 179.9f), PLANE, IDLE, true).roll();
        float b = sample(controller, attitude(0, 0, -179.9f), PLANE, IDLE, true).roll();
        check(a < 0 && b < 0, "deterministic recovery near inverted");
        float pitch = 35, roll = 179;
        // Allow the intentionally slower recovery to converge from an inverted airframe.
        for (int i = 0; i < 160; i++) {
            var frame = controller.sample(attitude(0, pitch, roll), PLANE, null, IDLE,
                    true, 0.15, 0.16, 0.45, -3);
            pitch += PLANE.pitchRate() * frame.pitch();
            roll += PLANE.rollRate() * frame.roll();
            check(frame.throttle() == 0 && frame.yaw() == 0, "level must preserve throttle and heading");
        }
        check(Math.abs(pitch + 3) < 0.06 && Math.abs(roll) < 0.06, "trimmed attitude");
        scenarios++;
    }

    private static void gradualRecovery() {
        for (var caps : new FlightControlCapabilities[] {PLANE,
                new FlightControlCapabilities("id", "HELICOPTER", true, 2, 2, 3, 180, 180, true)}) {
            var controller = new FlightController();
            var banked = attitude(0, 0, 75);
            check(sample(controller, banked, caps, new Input(0, 0, 1, 0, false), true).roll() == 1,
                    "manual bank remains full rate");
            float first = sample(controller, banked, caps, IDLE, true).roll();
            float second = sample(controller, banked, caps, IDLE, true).roll();
            check(Math.abs(first + .09f) < 1e-6 && Math.abs(second + .18f) < 1e-6,
                    "assistance ramps in after release");
        }
        scenarios++;
    }

    private static void rotorSafety() {
        for (var caps : new FlightControlCapabilities[] {HELI, GYRO}) {
            var controller = new FlightController();
            for (int i = 0; i < 100; i++) {
                var grounded = sample(controller, motion(0, 64, 0, 0, 0, 0, 0, true, 10, 20), caps, IDLE, true);
                check(grounded.status().equals("GROUND") && grounded.throttle() == 0, "no auto-launch");
            }
            var launch = sample(controller, motion(0, 64, 0, 0, 0, 0, 0, true, 10, 20), caps,
                    new Input(1, 0, 0, 0, false), true);
            check(launch.throttle() == 1, "manual spin-up");
            var waiting = sample(controller, motion(0, 75, 0, 0, 0, 0, 0, false, 0, 0), caps, IDLE, true);
            var empty = sample(controller, motion(0, 75, 0, 0, 0, 0, 0, false, 0, 20), caps, IDLE, true);
            check(waiting.status().equals("WAIT_HUD") && empty.status().equals("NO_POWER"), "HUD distinction");
            for (int i = 0; i < 50; i++) {
                var falling = sample(controller, motion(0, 75, 0, 0, -0.2, 0, 0, false, 10, 20), caps, IDLE, true);
                check(falling.status().equals("SPINUP") && falling.throttle() == 0, "no forced hover");
            }
            if (caps == GYRO) {
                for (int i = 0; i < 64; i++) {
                    sample(controller, motion(0, 75, 0, 0, 0.3, 0, 0, i < 20, 10, 20), caps,
                            new Input(1, 0, 0, 0, false), true);
                }
                for (int i = 0; i < 30; i++) {
                    var early = sample(controller, motion(0, 78, 0, 0, 0.3, 0, 0, false, 10, 20), caps, IDLE, true);
                    check(early.status().equals("SPINUP") && early.throttle() == 0, "incomplete pre-spin");
                }
            }
            var missing = controller.sample(attitude(0, 5, -5), caps, null, IDLE, true, 0.15, 0.16, 0.45, 0);
            check(missing.status().equals("STABILIZE") && missing.throttle() == 0, "missing pack data");
        }
        scenarios++;
    }

    private static void hoverHeadingAndRecapture() {
        for (var caps : new FlightControlCapabilities[] {HELI, GYRO}) {
            var controller = new FlightController();
            capture(controller, caps);
            var drift = motion(1, 81, 1, 0.1, 0.1, 0.1, 0, false, 10, 20);
            var correction = sample(controller, drift, caps, IDLE, true);
            check(correction.throttle() < 0 && correction.roll() > 0 && correction.pitch() < 0, "drift control");
            var turned = motion(1, 81, 1, 0.1, 0.1, 0.1, 90, false, 10, 20);
            correction = sample(controller, turned, caps, IDLE, true);
            check(correction.pitch() > 0 && correction.roll() > 0, "heading transform");
            var repositioned = motion(12, 74, -3, 0, 0, 0, 90, false, 10, 20);
            var manual = sample(controller, repositioned, caps, new Input(-1, -1, 1, 0, false), true);
            check(manual.throttle() == -1 && manual.pitch() == -1 && manual.roll() == 1, "manual takeover");
            var newTarget = sample(controller, repositioned, caps, IDLE, true);
            check(newTarget.throttle() == 0 && newTarget.pitch() == 0 && newTarget.roll() == 0,
                    "recapture instead of returning to old position");
        }
        scenarios++;
    }

    private static void lostAuthority() {
        var controller = new FlightController();
        capture(controller, HELI);
        var displaced = motion(2, 80, 0, 0, 0, 0, 0, false, 10, 20);
        for (int tick = 0; tick < 160; tick++) sample(controller, displaced, HELI, IDLE, true);
        var limited = sample(controller, displaced, HELI, IDLE, true);
        check(limited.status().equals("LIMIT") && limited.throttle() == 0 && limited.roll() == 0,
                "no lateral authority");
        var stick = sample(controller, displaced, HELI, new Input(0, 0, 1, 0, false), true);
        check(stick.roll() == 1, "manual access after degraded assistance");
        scenarios++;
    }

    private static void capture(FlightController controller, FlightControlCapabilities caps) {
        for (int i = 0; i < 40; i++) sample(controller, attitude(0, 0, 0), caps, IDLE, true);
        check(sample(controller, attitude(0, 0, 0), caps, IDLE, true).status().equals("HOVER"), "steady hover");
    }

    private static FlightControlCapabilities caps(String profile, boolean independent) {
        boolean plane = "AIRPLANE".equals(profile);
        return new FlightControlCapabilities("id", profile, independent, 5, 4, 4.5f,
                plane ? 75 : 48, plane ? 180 : 48, plane);
    }

    private static FlightSimContext attitude(float yaw, float pitch, float roll) {
        return new FlightSimContext("demo", "id", 0, 80, 0, 0, 0, 0, yaw, pitch, roll, 10, 20, 20, 20,
                false, 0, false);
    }

    private static FlightSimContext motion(double x, double y, double z, double vx, double vy, double vz,
                                           float yaw, boolean ground, float fuel, float maxFuel) {
        return new FlightSimContext("demo", "id", x, y, z, vx, vy, vz, yaw, 0, 0, fuel, maxFuel, 20, 20,
                ground, 0, false);
    }

    private static Frame sample(FlightController controller, FlightSimContext ctx,
                                FlightControlCapabilities caps, Input in, boolean assist) {
        var params = new VehicleFlightParams("id", "demo", caps.flightProfile(), 0.04f, 5, 4, 0,
                0, 45, 1, 64, 16);
        return controller.sample(ctx, caps, params, in, assist, 0.15, 0.16, 0.45, 0);
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
}
