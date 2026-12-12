package dev.mcoo.aerobatics.input;

import dev.mcoo.aerobatics.control.FlightController.Input;
import java.util.function.Supplier;

/** A snapshot, never a reference to a device. Controlify supplies deadzone-adjusted half axes. */
public record PadInput(float down, float up, float left, float right,
                       float increase, float decrease, float yawLeft, float yawRight,
                       float lateralLeft, float lateralRight) {
    public PadInput(float down, float up, float left, float right, float increase, float decrease,
                    float yawLeft, float yawRight) {
        this(down, up, left, right, increase, decrease, yawLeft, yawRight, 0, 0);
    }

    private static Supplier<PadInput> source = () -> null;

    public static void attach(Supplier<PadInput> reader) { source = reader; }

    public static Input read(Input keys, float yawRate, double sensitivity) {
        PadInput pad = source.get();
        return pad == null ? keys : pad.merge(keys, yawRate, sensitivity);
    }

    private static float half(float raw) {
        if (!Float.isFinite(raw) || raw < .025f) return 0;
        return raw > .985f ? 1 : raw;
    }

    public Input merge(Input keys, float yawRate, double sensitivity) {
        float thrust = half(increase) - half(decrease);
        float pitch = half(down) - half(up);
        float roll = half(right) - half(left);
        float yaw = half(yawRight) - half(yawLeft);
        float strafeLeft = half(lateralLeft), strafeRight = half(lateralRight);
        // The stick slews the heading target by at most one tick of available yaw.
        // Mouse sensitivity still applies only to physical mouse movement.
        double dx = keys.freeLook() ? 0 : keys.mouseDx() + yaw * yawRate / sensitivity;
        return new Input(keys.throttleHeld() ? keys.throttle() : thrust,
                keys.pitchHeld() ? keys.pitch() : pitch, keys.rollHeld() ? keys.roll() : roll,
                dx, keys.freeLook(), keys.throttleHeld() || half(increase) + half(decrease) > 0,
                keys.pitchHeld() || half(down) + half(up) > 0, keys.rollHeld() || half(left) + half(right) > 0,
                keys.lateralHeld() ? keys.lateral() : strafeRight - strafeLeft,
                keys.lateralHeld() || strafeLeft + strafeRight > 0);
    }
}
