package dev.mcoo.aerobatics.control;

import dev.flymetothemcoo.api.ShipProgram;
import dev.flymetothemcoo.api.ShipProgram.Phase;

/** One local pilot. Cruise is normalized to the pack's forward or reverse limit. */
public final class ShipPilot {
    private static final float ROLL_ACCEL = .26f;
    private static final float ROLL_BRAKE = .32f;
    private float cruise, yaw, pitch, roll, pullX, pullY, distance, lagY;
    private float lastX, lastY, olderX, olderY;
    private int hover, manual, lift;
    public static final int CONFIRM_TICKS = 10;
    private int takeoffTicks;
    private static final int SETTLE_TICKS = 15, RAMP_TICKS = 12;
    private int stableTicks;
    private double descentHeight;
    private static final int LAUNCH_TICKS = 14;

    public ShipProgram program(int landTicks, boolean descending, double agl) {
        if (landTicks > 0) {
            if (landTicks < CONFIRM_TICKS) return new ShipProgram(Phase.LANDING_CONFIRM,.2f*landTicks/CONFIRM_TICKS);
            if (descending) {
                if (descentHeight == 0) descentHeight = Math.max(.001,agl);
                return new ShipProgram(Phase.DESCENDING,.4f+.6f*(float)Math.clamp(1-agl/descentHeight,0,1));
            }
            descentHeight = 0;
            return settling() ? new ShipProgram(Phase.HOLDING,.2f+.2f*stableTicks/SETTLE_TICKS)
                    : new ShipProgram(Phase.LEVELING,.2f);
        }
        if (launching) return new ShipProgram(Phase.LIFT_OFF,1f-.6f*lift/LAUNCH_TICKS);
        if (takeoffTicks > 0) return new ShipProgram(Phase.TAKEOFF_CONFIRM,.4f*takeoffTicks/CONFIRM_TICKS);
        return ShipProgram.IDLE;
    }
    private boolean launching;
    public boolean settling() { return stableTicks > 0 && stableTicks <= SETTLE_TICKS; }

    public float landingLift(double agl, boolean level, double horizontalSpeed, double verticalSpeed) {
        if (!level || horizontalSpeed > .35 || (stableTicks <= SETTLE_TICKS && Math.abs(verticalSpeed) > .2)) {
            stableTicks = 0;
            return 0;
        }
        stableTicks = Math.min(SETTLE_TICKS + RAMP_TICKS, stableTicks + 1);
        if (stableTicks <= SETTLE_TICKS) return 0;
        double t = (stableTicks - SETTLE_TICKS) / (double)RAMP_TICKS;
        return -(float)(Math.clamp(agl * .085, .05, .28) * t*t*(3-2*t));
    }
    private boolean airborne;
    public int takeoffTicks() { return takeoffTicks; }
    private boolean accelerating, boosting;
    private int blockedDirection;

    public void cutThrottle(boolean forward) {
        blockedDirection = forward ? 1 : -1;
        if (cruise * blockedDirection >= 0 || boosting) cruise = 0;
        hover = 0;
        kick = 0;
        accelerating = boosting = false;
    }
    private float kick;
    public float cameraKick() { return kick; }

    public record Output(float drive, float lift, float yaw, float pitch, float roll,
                         float pullX, float pullY, float distance, float lagY) {}

    public void reset() {
        lastX = lastY = olderX = olderY = 0;
        cruise = yaw = pitch = roll = pullX = pullY = distance = lagY = 0;
        hover = manual = lift = 0;
        takeoffTicks = stableTicks = 0;
        launching = false;
        descentHeight = 0;
        airborne = false;
        accelerating = boosting = false;
        kick = 0;
        blockedDirection = 0;
    }

    private static float axis(double x) { return (float)Math.clamp(x,-1,1); }
    private static float ease(float current, float goal, float gain) {
        return Math.abs(current-goal) < .002f ? goal : current + (goal-current)*gain;
    }

    public Output sample(boolean ground, float bank, float elevation, float power, float vertical,
                         float turn, float tilt, float manualRoll, double dx, double dy, boolean tether,
                         boolean level, boolean boost, boolean look, double speed) {
        if (ground && airborne) reset();
        airborne = !ground;
        if (blockedDirection != 0) {
            if (power * blockedDirection > .05f || (blockedDirection > 0 && boost && power >= 0)) {
                power = 0;
                boost = false;
            } else blockedDirection = 0;
        }
        if (ground) {
            power = 0;
            boost = false;
            if (lift == 0) {
                takeoffTicks = vertical > .5f ? Math.min(CONFIRM_TICKS,takeoffTicks + 1) : 0;
                if (takeoffTicks == CONFIRM_TICKS) lift = LAUNCH_TICKS;
            }
            vertical = 0;
        } else takeoffTicks = 0;
        if (vertical < 0) lift = 0;
        launching = lift > 0;
        if (lift > 0) { lift--; vertical = Math.max(vertical, .85f); }
        boolean thrust = power > .05f && cruise >= 0 && cruise < 1;
        if (!ground && boost && !boosting) kick = .55f;
        else if (!ground && !boost && thrust && !accelerating) kick = .30f * power;
        else kick = ground || Math.abs(kick) < .055f ? 0 : -.48f * kick;
        accelerating = !ground && thrust;
        boosting = !ground && boost;
        if (ground && vertical <= 0) cruise = 0;
        else if (power > .05f) {
            cruise = Math.min(1, cruise + .044f * power);
            hover = 0;
        } else if (power < -.05f) {
            if (cruise > 0) {
                cruise = Math.max(0, cruise + .07f * power);
                if (cruise == 0) hover = 10;
            } else if (hover > 0) hover--;
            else cruise = Math.max(-1, cruise + .055f * power);
        } else {
            if (cruise < 0) cruise = Math.min(0, cruise + .1f);
            if (cruise == 0) hover = 0;
        }
        if (look || ground || tether) lastX = lastY = olderX = olderY = 0;
        else {
            // Filter only mouse movement. Unit gain preserves steady turns, with no long tail.
            float x = axis(dx / 2.8), y = axis(dy / 2.8);
            turn = axis(turn + .5f*x + .35f*lastX + .15f*olderX);
            tilt = axis(tilt + .5f*y + .35f*lastY + .15f*olderY);
            olderX = lastX;
            olderY = lastY;
            lastX = x;
            lastY = y;
        }
        if (look || ground) { pullX = pullY = yaw = pitch = 0; turn = tilt = 0; }
        else if (tether && turn == 0 && tilt == 0) {
            pullX += (float)(dx / 24);
            pullY += (float)(dy / 24);
            float radius = (float)Math.max(1,Math.hypot(pullX,pullY));
            pullX /= radius;
            pullY /= radius;
            turn = pullX;
            tilt = pullY;
            pullX = ease(pullX,0,.105f);
            pullY = ease(pullY,0,.105f);
        } else {
            pullX = pullY = 0;
            if (tether) {
                turn = axis(turn + dx / 2.8);
                tilt = axis(tilt + dy / 2.8);
            }
        }
        yaw = ease(yaw,turn,tether ? .39f : .76f);
        pitch = ease(pitch,tilt,tether ? .39f : .76f);
        if (manualRoll != 0) manual = 8;
        else if (manual > 0) manual--;
        float rollGoal = manualRoll;
        if (level && !ground && manual == 0 && !look && Math.abs(Math.cos(Math.toRadians(elevation))) > .18) {
            double horizon = Math.cos(Math.toRadians(elevation)) < 0 ? 180 : 0;
            double error = Math.IEEEremainder(horizon + 24*yaw - bank,360);
            rollGoal = Math.abs(error) < .4 ? 0 : .65f * axis(error/25);
        }
        // The sink consumes angular rate. Spend the whole reversal tick braking,
        // including when only a fraction of the braking step remains.
        if (ground) roll = 0;
        else if (manual > 0) {
            float target = axis(rollGoal);
            if (roll * target < 0) target = 0;
            float step = Math.abs(target) > Math.abs(roll) ? ROLL_ACCEL : ROLL_BRAKE;
            roll += Math.clamp(target - roll, -step, step);
        } else roll = ease(roll,rollGoal,.45f);
        distance = ease(distance,(float)Math.min(1.5,speed/45) + (boost ? 3.5f : 0),boost ? .26f : .16f);
        lagY = ease(lagY,-pitch*6,.32f);
        return new Output(boost && power >= 0 ? 1 : cruise,vertical,yaw,pitch,roll,pullX,pullY,distance,lagY);
    }
}
