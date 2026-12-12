package dev.mcoo.aerobatics.control;

import dev.flymetothemcoo.api.FlightControlCapabilities;
import dev.flymetothemcoo.api.FlightSimContext;
import dev.flymetothemcoo.api.VehicleFlightParams;
import static dev.mcoo.aerobatics.control.FlightController.*;

/** Position/velocity feedback in world space, then a rate loop in heading space. */
final class AutoHoverController {
    // API 1.1 documents ~67 full positive ticks for a cold ROTORCRAFT. This is
    // an input-history guard only. It never substitutes a fabricated power reading.
    private static final int COLD_START_TICKS = 67;
    private boolean holdingXZ, holdingY, supported, limited;
    private double x, y, z, initialVy;
    private int fullInputTicks, coastTicks, stableTicks, stressedTicks, stalledTicks;
    private double previousError;

    void reset() {
        holdingXZ = holdingY = supported = limited = false;
        fullInputTicks = coastTicks = stableTicks = stressedTicks = stalledTicks = 0;
        previousError = 0;
    }

    Frame sample(FlightSimContext c, FlightControlCapabilities caps, VehicleFlightParams p,
                 Input in, float yaw, boolean lateralHeld) {
        if (c.onGround()) {
            int held = in.throttle() == 1 ? Math.min(COLD_START_TICKS, fullInputTicks + 1) : 0;
            reset();
            fullInputTicks = held;
            return new Frame(in.throttle(), yaw, in.pitch(), in.roll(), "GROUND");
        }
        if (!positive(c.maxFuel()) || !positive(c.maxHealth())
                || !Float.isFinite(c.fuel()) || !Float.isFinite(c.health())) {
            reset();
            return level(c, caps, in, yaw, "WAIT_HUD");
        }
        if (c.fuel() <= 0 || c.health() <= 0) {
            reset();
            return new Frame(in.throttle(), yaw, in.pitch(), in.roll(), "NO_POWER");
        }
        if (p == null || !caps.instanceId().equals(p.instanceId())
                || !caps.flightProfile().equals(p.flightProfile()) || !positive(p.engineSpeed())
                || !Double.isFinite(c.x()) || !Double.isFinite(c.y()) || !Double.isFinite(c.z())
                || !Double.isFinite(c.velocityX()) || !Double.isFinite(c.velocityY())
                || !Double.isFinite(c.velocityZ())) {
            reset();
            return level(c, caps, in, yaw, "STABILIZE");
        }
        boolean moving = in.pitchHeld() || in.rollHeld() || lateralHeld;
        boolean climbing = in.throttleHeld();
        if (moving || climbing) {
            limited = false;
            stableTicks = stressedTicks = stalledTicks = 0;
        }
        if (limited) return level(c, caps, in, yaw, "LIMIT");
        // API 1.1 exposes no RPM or engine target. Require credible lift under neutral
        // collective before attempting altitude control. Never supply pre-spin power.
        if (!supported) {
            if (climbing) {
                coastTicks = 0;
                fullInputTicks = in.throttle() == 1 ? Math.min(COLD_START_TICKS, fullInputTicks + 1) : 0;
            } else if (++coastTicks == 4) {
                initialVy = c.velocityY();
            } else if (coastTicks >= 14) {
                // Compare across half a second to tolerate held 10 Hz frames. Normal
                // vertical drag alone can remove ~37% of a climb in that interval.
                double vy = c.velocityY();
                // A high-thrust gyrodyne can climb before it has finished spooling.
                // If pre-spin was not observed, wait for near-equilibrium motion.
                boolean unknownSpin = "ROTORCRAFT".equals(caps.flightProfile())
                        && fullInputTicks < COLD_START_TICKS;
                supported = (!unknownSpin || Math.abs(initialVy) < 0.03)
                        && vy >= -0.02 && Math.abs(vy - initialVy) <= 0.012 + 0.44 * Math.abs(initialVy);
                coastTicks = 0;
            }
            if (!climbing && fullInputTicks < COLD_START_TICKS) fullInputTicks = 0;
            if (!supported) return level(c, caps, in, yaw, "SPINUP");
        }
        if (moving) holdingXZ = false;
        if (climbing) holdingY = false;
        if (!moving && !holdingXZ) {
            x = c.x();
            z = c.z();
            holdingXZ = true;
        }
        if (!climbing && !holdingY) {
            y = c.y();
            holdingY = true;
        }
        double dx = x - c.x(), dz = z - c.z(), dy = y - c.y();
        double vx = c.velocityX(), vz = c.velocityZ(), vy = c.velocityY();
        double targetPitch = 0, targetRoll = 0;
        double tilt = Math.min(24, Math.min(caps.rollLimit(), caps.pitchLimit()));
        if (holdingXZ) {
            double radians = Math.toRadians(c.yaw());
            double cos = Math.cos(radians), sin = Math.sin(radians);
            // XZ basis in Minecraft: forward (-sin, cos), right (-cos, -sin).
            double ax = 0.0016 * dx - 0.066 * vx;
            double az = 0.0016 * dz - 0.066 * vz;
            double scale = Math.toDegrees(1.0 / Math.max(0.02, p.engineSpeed()));
            targetPitch = Math.clamp((-sin * ax + cos * az) * scale, -tilt, tilt);
            targetRoll = Math.clamp((-cos * ax - sin * az) * scale, -tilt, tilt);
        }
        float collective = holdingY ? axis(0.108 * dy - 3.4 * vy) : in.throttle();
        String status = "CAPTURE";
        if (moving || climbing) {
            status = "STABILIZE";
        } else {
            double error = Math.hypot(dx, dz) + Math.abs(dy);
            boolean stable = error < 0.35 && Math.abs(vy) < 0.012 && Math.hypot(vx, vz) < 0.018;
            stableTicks = stable ? Math.min(20, stableTicks + 1) : 0;
            if (stableTicks == 20) status = "HOVER";
            // Observe actual progress as lateral/vertical thrust, wind and spool state are
            // not advertised. A blocked or divergent loop stays off until the next input.
            boolean stressed = Math.abs(collective) >= 0.98 || Math.abs(targetPitch) >= tilt
                    || Math.abs(targetRoll) >= tilt;
            stressedTicks = stressed ? stressedTicks + 1 : 0;
            if (stable || error < previousError - 0.06) {
                previousError = error;
                stalledTicks = 0;
            } else {
                // Braking after release necessarily increases distance at first.
                previousError = stalledTicks == 0 ? error : Math.max(previousError, error);
                stalledTicks++;
            }
            if (stressedTicks >= 55 || stalledTicks >= 150 || error > 25) {
                reset();
                limited = true;
                return level(c, caps, in, yaw, "LIMIT");
            }
        }
        return new Frame(collective, yaw,
                in.pitchHeld() ? in.pitch() : attitude(targetPitch - c.pitch(), caps.pitchRate()),
                in.rollHeld() ? in.roll() : attitude(targetRoll - c.roll(), caps.rollRate()), status);
    }

    void releaseHold() {
        holdingXZ = holdingY = limited = false;
        stableTicks = stressedTicks = stalledTicks = 0;
        previousError = 0;
        if (!supported) fullInputTicks = coastTicks = 0;
    }

    private static Frame level(FlightSimContext c, FlightControlCapabilities caps,
                               Input in, float yaw, String status) {
        return new Frame(in.throttle(), yaw,
                in.pitchHeld() ? in.pitch() : attitude(-c.pitch(), caps.pitchRate()),
                in.rollHeld() ? in.roll() : attitude(-c.roll(), caps.rollRate()), status);
    }
}
