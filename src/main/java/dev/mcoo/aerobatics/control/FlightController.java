package dev.mcoo.aerobatics.control;

import dev.flymetothemcoo.api.FlightControlCapabilities;
import dev.flymetothemcoo.api.FlightSimContext;
import dev.flymetothemcoo.api.VehicleFlightParams;

/** One instance per local pilot. All rates are degrees per tick. */
public final class FlightController {
    /** Opposing keys command zero while still reserving that axis for the pilot. */
    public record Input(float throttle, float pitch, float roll, double mouseDx, boolean freeLook,
                        boolean throttleHeld, boolean pitchHeld, boolean rollHeld,
                        float lateral, boolean lateralHeld) {
        public Input {
            throttle = axis(throttle);
            pitch = axis(pitch);
            roll = axis(roll);
            lateral = axis(lateral);
            throttleHeld |= throttle != 0;
            pitchHeld |= pitch != 0;
            rollHeld |= roll != 0;
            lateralHeld |= lateral != 0;
        }

        public Input(float throttle, float pitch, float roll, double mouseDx, boolean freeLook,
                     boolean throttleHeld, boolean pitchHeld, boolean rollHeld) {
            this(throttle, pitch, roll, mouseDx, freeLook, throttleHeld, pitchHeld, rollHeld, 0, false);
        }

        public Input(float throttle, float pitch, float roll, double mouseDx, boolean freeLook) {
            this(throttle, pitch, roll, mouseDx, freeLook, false, false, false);
        }

        public static Input keys(boolean up, boolean down, boolean noseDown, boolean noseUp,
                                 boolean leftRoll, boolean rightRoll, double dx, boolean freeLook) {
            return new Input(Boolean.compare(up, down), Boolean.compare(noseDown, noseUp),
                    Boolean.compare(rightRoll, leftRoll), dx, freeLook,
                    up || down, noseDown || noseUp, leftRoll || rightRoll);
        }

        public Input withLateral(boolean left, boolean right) {
            return new Input(throttle, pitch, roll, mouseDx, freeLook, throttleHeld, pitchHeld, rollHeld,
                    Boolean.compare(right, left), left || right);
        }

        private Input withMousePitch(float command) {
            return new Input(throttle, command, roll, mouseDx, freeLook, throttleHeld, true, rollHeld,
                    lateral, lateralHeld);
        }
    }
    public record Frame(float throttle, float yaw, float pitch, float roll, String status) {
        public Frame {
            throttle = axis(throttle);
            yaw = axis(yaw);
            pitch = axis(pitch);
            roll = axis(roll);
        }
    }

    private enum Mode { LEVEL, HOVER, SPACESHIP, UNSUPPORTED }

    private static Mode mode(String profile) {
        return switch (profile) {
            case "AIRPLANE" -> Mode.LEVEL;
            case "HELICOPTER", "ROTORCRAFT" -> Mode.HOVER;
            case "SPACESHIP" -> Mode.SPACESHIP;
            case null, default -> Mode.UNSUPPORTED;
        };
    }

    private final MouseAxisController heading = new MouseAxisController();
    private final MouseAxisController mousePitch = new MouseAxisController();
    private final AutoHoverController hover = new AutoHoverController();
    private String instance;
    private String profile;
    private int recoveryDirection;
    private float recoveryPitch, recoveryRoll;

    public static boolean supports(FlightControlCapabilities c) {
        return c != null && c.independentAxes() && mode(c.flightProfile()) != Mode.UNSUPPORTED
                && c.instanceId() != null && !c.instanceId().isBlank()
                && positive(c.pitchLimit()) && positive(c.rollLimit())
                && positive(c.yawRate()) && positive(c.pitchRate()) && positive(c.rollRate());
    }

    public static boolean rotorAxes(FlightControlCapabilities caps) {
        return caps != null && "HELICOPTER".equals(caps.flightProfile()) && caps.pitchLimit() >= 180;
    }

    public void reset() {
        instance = profile = null;
        recoveryDirection = 0;
        recoveryPitch = recoveryRoll = 0;
        heading.reset();
        mousePitch.reset();
        hover.reset();
    }

    public Frame sample(FlightSimContext ctx, FlightControlCapabilities caps, VehicleFlightParams params,
                        Input in, boolean assist, double sensitivity, double response, double damping, double trim) {
        return sample(ctx, caps, params, in, 0, assist, sensitivity, response, damping, trim);
    }

    public Frame sample(FlightSimContext ctx, FlightControlCapabilities caps, VehicleFlightParams params,
                        Input in, double mouseDy, boolean assist, double sensitivity, double response,
                        double damping, double trim) {
        if (!supports(caps) || ctx == null || !caps.instanceId().equals(ctx.instanceId())
                || !Float.isFinite(ctx.yaw()) || !Float.isFinite(ctx.pitch()) || !Float.isFinite(ctx.roll())) {
            reset();
            return new Frame(0, 0, 0, 0, "MANUAL");
        }
        if (!caps.instanceId().equals(instance) || !caps.flightProfile().equals(profile)) {
            reset();
            instance = caps.instanceId();
            profile = caps.flightProfile();
        }
        Mode mode = mode(profile);
        boolean bodyAxes = (mode == Mode.LEVEL || mode == Mode.SPACESHIP) && caps.pitchLimit() >= 180;
        boolean rotorAxes = rotorAxes(caps);
        double gain = setting(sensitivity, 0.01, 1, 0.15);
        double spring = setting(response, 0.05, 0.30, 0.16);
        double brake = setting(damping, 0.10, 0.85, 0.45);
        float yaw;
        if (rotorAxes) {
            yaw = heading.sampleRotor(caps.yawRate(), in.mouseDx(), in.freeLook(), gain, spring, brake);
        } else if (bodyAxes) {
            yaw = heading.sampleBody(caps.yawRate(), in.mouseDx(), in.freeLook(), gain, spring, brake);
        } else {
            yaw = heading.sample(ctx.yaw(), caps.yawRate(), in.mouseDx(), in.freeLook(), gain, spring, brake);
        }
        if (ctx.onGround() || in.freeLook() || in.pitchHeld()) {
            mousePitch.reset();
        } else {
            // The host applies a pitch rate, so the mouse can pass through vertical on body-axis channels.
            float command = rotorAxes
                    ? mousePitch.sampleRotor(caps.pitchRate(), mouseDy, false, gain, spring, brake)
                    : mousePitch.sampleBody(caps.pitchRate(), mouseDy, false, gain, spring, brake);
            if (command != 0) in = in.withMousePitch(command);
        }
        float throttle = in.throttle();
        float pitch = in.pitch();
        float roll = in.roll();
        if (!assist || mode == Mode.SPACESHIP) {
            recoveryDirection = 0;
            recoveryPitch = recoveryRoll = 0;
            hover.reset();
            return new Frame(throttle, yaw, pitch, roll, "MANUAL");
        }
        if (mode == Mode.HOVER) {
            if (rotorAxes && !ctx.onGround()) {
                if (in.pitchHeld() || in.rollHeld()) {
                    hover.releaseHold();
                    recoveryPitch = recoveryRoll = 0;
                    return new Frame(throttle, yaw, pitch, roll, "MANUAL");
                }
                if (Math.abs(ctx.pitch()) > 40 || Math.abs(ctx.roll()) > 40) {
                    hover.releaseHold();
                    return easeRecovery(levelBody(ctx, caps, throttle, yaw, 0), in, .55f);
                }
            }
            Frame hoverFrame = hover.sample(ctx, caps, params, in, yaw, rotorAxes && in.lateralHeld());
            return "HELICOPTER".equals(profile) && !ctx.onGround() ? easeRecovery(hoverFrame, in, .55f) : hoverFrame;
        }
        if (ctx.onGround()) {
            recoveryDirection = 0;
            recoveryPitch = recoveryRoll = 0;
            return new Frame(throttle, yaw, pitch, roll, "GROUND");
        }
        if (bodyAxes) {
            // Let a held body rotation complete its maneuver without the other axis leveling it.
            if (in.pitchHeld() || in.rollHeld()) {
                recoveryPitch = recoveryRoll = 0;
                return new Frame(throttle, yaw, pitch, roll, "MANUAL");
            }
            return easeRecovery(levelBody(ctx, caps, throttle, yaw, setting(trim, -15, 15, 0)), in, .65f);
        }
        if (!in.pitchHeld()) {
            double limit = Math.min(15, caps.pitchLimit());
            pitch = level(setting(trim, -limit, limit, 0) - ctx.pitch(), caps.pitchRate());
        }
        if (!in.rollHeld()) {
            double error = wrap(-ctx.roll());
            // Keep the chosen recovery direction through quantisation noise around inverted.
            if (Math.abs(error) > 174) {
                if (recoveryDirection == 0) recoveryDirection = error < 0 ? -1 : 1;
                error = recoveryDirection * Math.abs(error);
            } else {
                recoveryDirection = 0;
            }
            roll = level(error, caps.rollRate());
        } else {
            recoveryDirection = 0;
        }
        return easeRecovery(new Frame(throttle, yaw, pitch, roll, "LEVEL"), in, .65f);
    }

    private Frame easeRecovery(Frame frame, Input in, float limit) {
        recoveryPitch = in.pitchHeld() ? 0 : easeRate(frame.pitch(), recoveryPitch, limit);
        recoveryRoll = in.rollHeld() ? 0 : easeRate(frame.roll(), recoveryRoll, limit);
        return new Frame(frame.throttle(), frame.yaw(), in.pitchHeld() ? frame.pitch() : recoveryPitch,
                in.rollHeld() ? frame.roll() : recoveryRoll, frame.status());
    }

    private static float easeRate(float target, float previous, float limit) {
        // Ramp up slowly, but honor a smaller correction immediately near the target.
        float magnitude = previous * target > 0 ? Math.abs(previous) : 0;
        return Math.copySign(Math.min(Math.abs(target), Math.min(limit, magnitude + .09f)), target);
    }

    private static Frame levelBody(FlightSimContext ctx, FlightControlCapabilities caps,
                                   float throttle, float yaw, double trim) {
        double pitch = ctx.pitch(), bank = ctx.roll();
        if (Math.abs(pitch) > 90) {
            pitch = wrap(180 - pitch);
            bank = wrap(bank + 180);
        }
        // Rz(-bank) Rx(trim-pitch) is the rotation to level in the current body frame.
        double p = Math.toRadians(trim - pitch) / 2, r = Math.toRadians(-bank) / 2;
        double x = Math.sin(p) * Math.cos(r), z = Math.cos(p) * Math.sin(r);
        double w = Math.cos(p) * Math.cos(r);
        double sin = Math.sqrt(Math.max(0, 1 - w*w));
        double gain = sin < 1e-8 ? 0 : Math.copySign(Math.toDegrees(2 * Math.atan2(sin, Math.abs(w))) / sin, w);
        return new Frame(throttle, yaw, level(x * gain, caps.pitchRate()),
                level(z * gain, caps.rollRate()), "LEVEL");
    }

    private static float level(double error, float rate) {
        return Math.abs(error) <= 0.05 ? 0 : axis(error * 0.085 / rate);
    }

    /** The host applies rates directly. A proportional rate tapers smoothly towards zero. */
    static float attitude(double error, float rate) {
        return Math.abs(error) <= 0.05 ? 0 : axis(error * 0.19 / rate);
    }

    static boolean positive(float value) {
        return Float.isFinite(value) && value > 0;
    }

    private static double setting(double value, double lo, double hi, double fallback) {
        return Double.isFinite(value) ? Math.clamp(value, lo, hi) : fallback;
    }

    static float axis(double value) {
        return Double.isFinite(value) ? (float) Math.clamp(value, -1, 1) : 0;
    }

    static double wrap(double angle) {
        double a = angle % 360;
        return a >= 180 ? a - 360 : a < -180 ? a + 360 : a;
    }
}
