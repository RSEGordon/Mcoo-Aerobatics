package dev.mcoo.aerobatics.input;

import dev.mcoo.aerobatics.control.FlightController.Input;
import java.util.function.Supplier;

/** A snapshot, never a reference to a device. Controlify supplies deadzone-adjusted half axes. */
public record PadInput(float down, float up, float left, float right,
                       float increase, float decrease, float yawLeft, float yawRight,
                       float lateralLeft, float lateralRight, float forward, float backward) {
    public PadInput(float down, float up, float left, float right, float increase, float decrease,
                    float yawLeft, float yawRight, float lateralLeft, float lateralRight) {
        this(down, up, left, right, increase, decrease, yawLeft, yawRight, lateralLeft, lateralRight, 0, 0);
    }

    public PadInput(float down, float up, float left, float right, float increase, float decrease,
                    float yawLeft, float yawRight) {
        this(down, up, left, right, increase, decrease, yawLeft, yawRight, 0, 0);
    }

    private static Supplier<PadInput> source = () -> null;

    public static void attach(Supplier<PadInput> reader) { source = reader; }

    public static PadInput current() { return source.get(); }

    public static Input read(Input keys, float yawRate, double sensitivity) {
        return read(keys, yawRate, sensitivity, 0);
    }

    public static Input read(Input keys, float yawRate, double sensitivity, double stickCurve) {
        PadInput pad = current();
        return pad == null ? keys : pad.merge(keys, yawRate, sensitivity, stickCurve);
    }

    private static float half(float raw) {
        if (!Float.isFinite(raw) || raw < .025f) return 0;
        return raw > .985f ? 1 : raw;
    }

    public float vertical() { return half(increase) - half(decrease); }

    public float yaw(double stickCurve) { return shape(half(yawRight) - half(yawLeft), bounded(stickCurve)); }

    public float longitudinal(double stickCurve) {
        return shape(half(forward) - half(backward), bounded(stickCurve));
    }

    private static double bounded(double stickCurve) {
        return Double.isFinite(stickCurve) ? Math.clamp(stickCurve, -1, 1) : 0;
    }

    public Input merge(Input keys, float yawRate, double sensitivity) {
        return merge(keys, yawRate, sensitivity, 0);
    }

    public Input merge(Input keys, float yawRate, double sensitivity, double stickCurve) {
        double curve = bounded(stickCurve);
        float thrust = vertical();
        float pitch = shape(half(down) - half(up), curve);
        float roll = shape(half(right) - half(left), curve);
        float yaw = shape(half(yawRight) - half(yawLeft), curve);
        float strafeLeft = half(lateralLeft), strafeRight = half(lateralRight);
        // The stick slews the heading target by at most one tick of available yaw.
        // Mouse sensitivity still applies only to physical mouse movement.
        double dx = keys.freeLook() ? 0 : keys.mouseDx() + yaw * yawRate / sensitivity;
        return new Input(keys.throttleHeld() ? keys.throttle() : thrust,
                keys.pitchHeld() ? keys.pitch() : pitch, keys.rollHeld() ? keys.roll() : roll,
                dx, keys.freeLook(), keys.throttleHeld() || half(increase) + half(decrease) > 0,
                keys.pitchHeld() || half(down) + half(up) > 0, keys.rollHeld() || half(left) + half(right) > 0,
                keys.lateralHeld() ? keys.lateral() : shape(strafeRight - strafeLeft, curve),
                keys.lateralHeld() || strafeLeft + strafeRight > 0);
    }

    private static float shape(float value, double curve) {
        double magnitude = Math.abs(value);
        double shaped = curve >= 0 ? magnitude * magnitude * magnitude : magnitude * (2 - magnitude);
        return Math.copySign((float) (magnitude + (shaped - magnitude) * Math.abs(curve)), value);
    }
}
