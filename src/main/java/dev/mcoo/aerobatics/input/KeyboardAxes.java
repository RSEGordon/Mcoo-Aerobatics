package dev.mcoo.aerobatics.input;

import dev.mcoo.aerobatics.control.FlightController.Input;

/** Three-tick linear ramp for digital keys. Analog input is merged separately. */
public final class KeyboardAxes {
    private float throttle;
    private float pitch;
    private float roll;
    private float lateral;

    public Input sample(Input keys) {
        return sample(keys, false);
    }

    public Input sample(Input keys, boolean helicopter) {
        float cyclicRamp = helicopter ? .2f : 1f / 3f;
        throttle = step(throttle, keys.throttle(), keys.throttleHeld(), 1f / 3f);
        pitch = step(pitch, keys.pitch(), keys.pitchHeld(), cyclicRamp);
        roll = step(roll, keys.roll(), keys.rollHeld(), cyclicRamp);
        lateral = step(lateral, keys.lateral(), keys.lateralHeld(), .2f);
        return new Input(throttle, pitch, roll, keys.mouseDx(), keys.freeLook(),
                keys.throttleHeld(), keys.pitchHeld(), keys.rollHeld(), lateral, keys.lateralHeld());
    }

    public void reset() {
        throttle = pitch = roll = lateral = 0;
    }

    private static float step(float value, float target, boolean held, float ramp) {
        if (target == 0 && held) return 0;
        if (value * target < 0) value = 0;
        float step = target == 0 ? .5f : ramp;
        float difference = target - value;
        return Math.abs(difference) <= step ? target : value + Math.copySign(step, difference);
    }
}
