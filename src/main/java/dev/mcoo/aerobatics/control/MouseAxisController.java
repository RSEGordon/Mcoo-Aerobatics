package dev.mcoo.aerobatics.control;

import static dev.mcoo.aerobatics.control.FlightController.*;

/** Rate feedback uses the previous command, never a difference of repeated telemetry frames. */
final class MouseAxisController {
    private boolean anchored;
    private double target;
    private double rate;
    private double bodyRemaining;
    private double direction;
    private int idleTicks;
    private static final double MAX_PENDING_DEGREES = 120;
    private static final int IDLE_GRACE_TICKS = 2;
    private static final double IDLE_RETENTION = 0.92;

    void reset() {
        anchored = false;
        target = rate = bodyRemaining = direction = 0;
        idleTicks = 0;
    }

    float sample(float actual, float maxRate, double dx, boolean freeLook,
                 double sensitivity, double response, double damping) {
        if (freeLook) {
            reset();
            return 0;
        }
        if (!anchored) {
            anchored = true;
            target = actual;
        }
        double error = updateRemaining(wrap(target - actual), dx * sensitivity, MAX_PENDING_DEGREES, IDLE_RETENTION);
        target = wrap(actual + error);
        return command(error, maxRate, response, damping);
    }

    float sampleBody(float maxRate, double dx, boolean freeLook, double sensitivity,
                     double response, double damping) {
        return sampleBody(maxRate, maxRate, dx * sensitivity, freeLook, response, damping,
                MAX_PENDING_DEGREES, IDLE_RETENTION);
    }

    float sampleRotor(float maxRate, double dx, boolean freeLook, double sensitivity,
                      double response, double damping) {
        return sampleBody(maxRate, maxRate * 0.75, dx * sensitivity * 0.8, freeLook, response, damping,
                42, 0.78);
    }

    private float sampleBody(float maxRate, double limit, double movement, boolean freeLook,
                             double response, double damping, double pending, double retention) {
        if (freeLook) {
            reset();
            return 0;
        }
        bodyRemaining = updateRemaining(bodyRemaining, movement, pending, retention);
        float fraction = command(bodyRemaining, (float) limit, response, damping);
        bodyRemaining -= fraction * limit;
        return axis(fraction * limit / maxRate);
    }

    private double updateRemaining(double remaining, double movement, double pending, double retention) {
        if (Double.isFinite(movement) && movement != 0) {
            idleTicks = 0;
            double next = Math.clamp(remaining + movement, -pending, pending);
            direction = Math.signum(next);
            return next;
        }
        idleTicks = Math.min(IDLE_GRACE_TICKS + 1, idleTicks + 1);
        if (remaining * direction <= 0 || Math.abs(remaining) < 0.04) return 0;
        // Relax the outstanding angle towards the actual heading after input ends.
        return idleTicks > IDLE_GRACE_TICKS ? remaining * retention : remaining;
    }

    private float command(double error, float maxRate, double response, double damping) {
        // Account for command motion during a typical 10 Hz sample-and-hold.
        // Damping opposes velocity instead of adding more lag at its highest setting.
        double desired = Math.abs(error) < 0.04 ? 0
                : Math.clamp((error - 1.5 * rate) * response - damping * rate, -maxRate, maxRate);
        if (idleTicks != 0 && desired * direction < 0) desired = 0;
        double acceleration = maxRate * 0.22;
        rate += Math.clamp((desired - rate) * 0.48, -acceleration, acceleration);
        if (desired == 0 && Math.abs(rate) < 0.004) rate = 0;
        rate = Math.clamp(rate, -maxRate, maxRate);
        return axis(rate / maxRate);
    }
}
