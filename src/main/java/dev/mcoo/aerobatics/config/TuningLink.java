package dev.mcoo.aerobatics.config;

/** Each row describes one driver's preference. Reversing the same drag restores the baseline. */
public final class TuningLink {
    // Gear, drift, handbrake, stiffness, agility. Values are fractions of the primary movement.
    private static final double[][] WEIGHTS = {
            {1, -.25, -.20, .25, -.30},
            {-.30, 1, .55, .20, .40},
            {-.15, .40, 1, .15, .20},
            {.20, -.15, -.20, 1, .25},
            {-.25, .25, .15, .25, 1}
    };
    private int active = -1;
    private double[] baseline;

    public double[] move(double[] current, int index, double target) {
        return move(current, index, target, new double[]{-1, -1, -1, -1, -1}, new double[]{1, 1, 1, 1, 1});
    }

    public double[] move(double[] current, int index, double target, double[] min, double[] max) {
        if (active != index) {
            active = index;
            baseline = current.clone();
        }
        double clampedTarget = Math.clamp(target, min[index], max[index]);
        double delta = clampedTarget - baseline[index];
        double[] next = baseline.clone();
        for (int i = 0; i < next.length; i++) {
            double change = Math.rint(delta * WEIGHTS[index][i] * 100) / 100;
            next[i] = Math.clamp(baseline[i] + change, min[i], max[i]);
        }
        next[index] = clampedTarget;
        return next;
    }

    public void reset() { active = -1; }
}
