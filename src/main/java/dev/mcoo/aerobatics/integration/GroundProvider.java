package dev.mcoo.aerobatics.integration;

import dev.flymetothemcoo.api.*;
import dev.mcoo.aerobatics.AerobaticsClient;
import dev.mcoo.aerobatics.config.Settings;
import dev.mcoo.aerobatics.input.PadInput;
import dev.mcoo.aerobatics.input.PilotAxes;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public final class GroundProvider implements GroundControlProvider {
    private static String owner;
    private static boolean rear;
    public static boolean rearView() { return rear && ready() && AerobaticsClient.settings().groundEnabled; }
    private static Supplier<Pedals> pad = () -> null;
    private final KeyMapping[] keys;
    private final Settings settings;
    private final List<String> priority;
    private CameraOverrideHandle camera;
    private float offset, followTarget;
    private boolean padCamera;
    private static final CameraFollowOptions PAD_FOLLOW = new CameraFollowOptions(true, true, true,
            true, true, true, true, true);
    private float gasKey, brakeKey, steering;
    private static final boolean HAS_PEDALS = hasPedals();
    private static final boolean HAS_TUNING = hasTuning();
    private static final boolean HAS_BOUNDS = hasBounds();
    private static boolean hasPedals() {
        try { GroundInputSink.class.getMethod("setBrakePressure", float.class); return true; }
        catch (NoSuchMethodException ignored) { return false; }
    }
    private static boolean hasTuning() {
        try { GroundInputSink.class.getMethod("setTuning", GroundTuning.class); return true; }
        catch (NoSuchMethodException | NoClassDefFoundError ignored) { return false; }
    }
    private static boolean hasBounds() {
        try { GroundVehicleParams.class.getMethod("tuningBounds"); return true; }
        catch (NoSuchMethodException | NoClassDefFoundError ignored) { return false; }
    }
    public static boolean supportsTuning() { return HAS_TUNING; }

    /** Returns {@code {min[5], max[5]}} for the currently driven ground vehicle, or full [-1, 1]. */
    public static double[][] currentTuningBounds() {
        double[] min = {-1, -1, -1, -1, -1}, max = {1, 1, 1, 1, 1};
        if (!HAS_BOUNDS) return new double[][]{min, max};
        var params = FlyMeApi.currentGroundParams();
        if (params.isEmpty()) return new double[][]{min, max};
        var b = params.get().tuningBounds();
        return new double[][]{
            {b.gearMin(), b.driftMin(), b.brakeMin(), b.suspensionMin(), b.steeringMin()},
            {b.gearMax(), b.driftMax(), b.brakeMax(), b.suspensionMax(), b.steeringMax()}
        };
    }

    public static String currentGroundProfile() {
        return FlyMeApi.currentGroundParams().map(GroundVehicleParams::groundProfile).orElse("");
    }

    public static boolean pausedCamera(Minecraft mc) {
        return owner != null && mc.isPaused() && mc.isWindowActive() && mc.player != null
                && mc.player.isPassenger() && AerobaticsClient.settings().groundEnabled
                && FlyMeApi.currentGroundStatus().filter(s -> owner.equals(s.instanceId())).isPresent();
    }
    private static final CameraFollowOptions FOLLOW = new CameraFollowOptions(true, false, true,
            true, false, false, false, true);

    public record Pedals(float drive, float reverse, float left, float right, boolean handbrake,
                         float lookX, float lookY, boolean rearView) {}
    public static void attach(Supplier<Pedals> source) { pad = source; }

    private GroundProvider(KeyMapping[] keys, Settings settings) {
        this.keys = keys;
        this.settings = settings;
        priority = Arrays.stream(keys).map(KeyMapping::getName).toList();
    }

    public static boolean register(KeyMapping[] keys, Settings settings, String version) {
        return FlyMeApi.registerGroundControlProvider(new GroundProvider(keys, settings),
                ProviderMetadata.of(AerobaticsClient.MOD_ID, "Mcoo Like Jagger", version));
    }

    private static boolean ready() {
        var mc = Minecraft.getInstance();
        return mc.player != null && mc.player.isPassenger() && mc.isWindowActive() && !mc.isPaused()
                && mc.gui.screen() == null && mc.gui.overlay() == null;
    }

    public static boolean driving() {
        return owner != null && AerobaticsClient.settings().groundEnabled && ready()
                && FlyMeApi.currentGroundStatus().filter(s -> s.instanceId().equals(owner)).isPresent();
    }

    @Override public boolean isActive(GroundControlContext ctx) {
        return settings.groundEnabled && FlyMeApi.currentGroundStatus()
                .filter(s -> ctx.instanceId().equals(s.instanceId())).isPresent();
    }

    @Override public boolean sample(GroundControlContext ctx, GroundInputSink sink) {
        if (!sink.requestDrift()) return false;
        owner = ctx.instanceId();
        if (!ready()) {
            gasKey = brakeKey = steering = 0;
            rear = false;
            if (!Minecraft.getInstance().isWindowActive()) releaseCamera();
            else if (camera != null) {
                if (padCamera) camera.setGroundLook(0,0);
                else camera.setThirdPersonYawOffset(offset);
            }
            sink.set(0, 0, false, false);
            return true;
        }
        Pedals p = pad.get();
        boolean w = keys[0].isDown(), s = keys[1].isDown(), a = keys[2].isDown(), d = keys[3].isDown();
        boolean padDrive = !w && !s && p != null && (p.drive() > .05f || p.reverse() > .05f);
        float stick = p == null ? 0 : p.left() - p.right();
        boolean padTurn = !a && !d && Math.abs(stick) > .08f;
        gasKey = padDrive || s && !w ? 0 : PilotAxes.step(gasKey, w ? 1 : 0, w, .2f);
        brakeKey = padDrive || w && !s ? 0 : PilotAxes.step(brakeKey, s ? 1 : 0, s, .34f);
        steering = padTurn ? 0 : PilotAxes.step(steering, Boolean.compare(a,d), a || d, .45f);
        float gas = padDrive ? p.drive() : gasKey;
        float pressure = padDrive ? p.reverse() : brakeKey;
        float throttle = gas > .05f ? gas : -pressure;
        float steer = padTurn ? PadInput.shape(Math.copySign((Math.abs(stick) - .08f) / .92f, stick), settings.groundCurve) : steering;
        boolean brake = gas > .05f && pressure > .05f && (!HAS_PEDALS || !sink.setBrakePressure(pressure));
        boolean hand = keys[4].isDown() || p != null && p.handbrake();
        float slip = ctx.forwardSpeedMps() > 2 && Float.isFinite(ctx.driftAngleDeg()) ? ctx.driftAngleDeg() : 0;
        if (settings.counterAssist && !hand && Math.abs(slip) > 18 && steer * slip < 0) {
            steer += Math.copySign(Math.min(.45f, (Math.abs(slip) - 18) / 48), slip);
        }
        boolean first = Minecraft.getInstance().options.getCameraType().isFirstPerson();
        if (padCamera != (p != null)) releaseCamera();
        padCamera = p != null;
        if ((padCamera || !first) && !FlightProvider.freeLook()) {
            camera = FlyMeApi.requestCameraOverride(AerobaticsClient.MOD_ID, owner, padCamera ? PAD_FOLLOW : FOLLOW).orElse(null);
            // Two low-pass stages ease into a new slide and slow down before reversing.
            // FlyMe interpolates these samples on the render clock.
            float speedWeight = Math.clamp((ctx.forwardSpeedMps() - 2f) / 4f, 0f, 1f);
            float slipWeight = Math.clamp((Math.abs(slip) - 1f) / 3f, 0f, 1f);
            float follow = settings.driftCamera && slip != 0 ? -slip * .65f * speedWeight * slipWeight : 0;
            followTarget += (follow - followTarget) * .36f;
            offset += Math.clamp((followTarget - offset) * .36f, -4f, 4f);
            if (follow == 0 && Math.abs(offset) < .05f && Math.abs(followTarget) < .05f) offset = followTarget = 0;
            if (camera != null) camera.setThirdPersonOffset((float)settings.groundRight,
                    (float)settings.groundUp, (float)settings.groundDistance);
            if (camera != null && p != null) {
                rear = p.rearView();
                double length = Math.hypot(p.lookX(), p.lookY());
                float gain = length > .1 ? (float)((Math.min(1, length) - .1) / (.9 * length)) : 0;
                float yaw = gain > 0 ? p.lookX() * gain * 150 : first ? 0 : offset;
                camera.setGroundLook(yaw, p.lookY() * gain * 65);
            } else if (camera != null) camera.setThirdPersonYawOffset(offset);
        } else releaseCamera();
        if (HAS_TUNING) {
            sink.setTuning(new GroundTuning((float)settings.groundGear, (float)settings.groundDrift,
                    (float)settings.groundBrake, (float)settings.groundSuspension, (float)settings.groundSteering));
        }
        sink.set(brake ? 0 : throttle, steer, brake, hand);
        return true;
    }

    @Override public List<String> priorityKeyMappings() { return driving() ? priority : List.of(); }
    private void releaseCamera() {
        rear = false;
        if (camera != null) camera.close();
        camera = null;
        offset = followTarget = 0;
    }
    @Override public void onControlLost() { owner = null; gasKey = brakeKey = steering = 0; releaseCamera(); }
}
