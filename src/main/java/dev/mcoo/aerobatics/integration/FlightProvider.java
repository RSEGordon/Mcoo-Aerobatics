package dev.mcoo.aerobatics.integration;

import dev.flymetothemcoo.api.AdvancedVehicleInputSink;
import dev.flymetothemcoo.api.CameraFollowOptions;
import dev.flymetothemcoo.api.CameraOverrideHandle;
import dev.flymetothemcoo.api.FlightControlCapabilities;
import dev.flymetothemcoo.api.FlightSimContext;
import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.IndependentFlightSimControlProvider;
import dev.flymetothemcoo.api.VehicleInputSink;
import dev.mcoo.aerobatics.AerobaticsClient;
import dev.mcoo.aerobatics.config.Settings;
import dev.mcoo.aerobatics.control.FlightController;
import dev.mcoo.aerobatics.input.PadInput;
import dev.mcoo.aerobatics.input.KeyboardAxes;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public final class FlightProvider implements IndependentFlightSimControlProvider {
    private static final MethodHandle CAMERA_OFFSET = findCameraMethod("setThirdPersonOffset",
            float.class, float.class, float.class);
    private static final MethodHandle VIEW_PITCH = findCameraMethod("setViewPitchOffset", float.class);
    private static final MethodHandle VIEW_PITCH_LOCK = findCameraMethod("setViewPitchLocked", boolean.class);
    private static final MethodHandle ROTOR_AXES = findRotorMethod();
    private final FlightController controller = new FlightController();
    private final KeyboardAxes keyboard = new KeyboardAxes();
    private final Settings settings;
    private final KeyMapping[] keys;
    private CameraOverrideHandle camera;
    private String owner;
    private String assistance;
    private double dx;
    private float viewPitch;
    private boolean interrupted;

    public FlightProvider(Settings settings, KeyMapping[] keys) {
        this.settings = settings;
        this.keys = keys;
    }

    private static MethodHandle findCameraMethod(String name, Class<?>... args) {
        try {
            MethodHandle request = MethodHandles.publicLookup().findVirtual(CameraOverrideHandle.class, name,
                    MethodType.methodType(boolean.class, args));
            return request.asType(request.type().changeReturnType(void.class));
        } catch (NoSuchMethodException | IllegalAccessException ignored) {
            return null;
        }
    }

    private static MethodHandle findRotorMethod() {
        try {
            return MethodHandles.publicLookup().findVirtual(AdvancedVehicleInputSink.class, "setRotorAxes",
                    MethodType.methodType(void.class, float.class, float.class, float.class, float.class, float.class));
        } catch (NoSuchMethodException | IllegalAccessException ignored) {
            return null;
        }
    }

    private static void setRotorAxes(AdvancedVehicleInputSink axes, FlightController.Frame frame, float strafe) {
        try {
            ROTOR_AXES.invokeExact(axes, frame.throttle(), frame.yaw(), frame.pitch(), frame.roll(), strafe);
        } catch (RuntimeException | Error ex) {
            throw ex;
        } catch (Throwable ex) {
            throw new IllegalStateException("Cannot submit helicopter flight input", ex);
        }
    }

    public static boolean supportsCameraOffset() {
        return CAMERA_OFFSET != null;
    }

    private void applyCameraOffset(boolean airplane) {
        try {
            // A declined optional position adjustment does not affect flight arbitration.
            if (CAMERA_OFFSET != null) {
                CAMERA_OFFSET.invokeExact(camera, (float) settings.cameraRight,
                        (float) settings.cameraUp, (float) settings.cameraDistance);
            }
            if (VIEW_PITCH != null) VIEW_PITCH.invokeExact(camera, viewPitch);
            if (VIEW_PITCH_LOCK != null) VIEW_PITCH_LOCK.invokeExact(camera, airplane);
        } catch (RuntimeException | Error ex) {
            throw ex;
        } catch (Throwable ex) {
            throw new IllegalStateException("Cannot submit the camera offset", ex);
        }
    }

    private static boolean acceptsInput() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null && mc.player.isPassenger() && mc.level != null
                && mc.gui.screen() == null && mc.gui.overlay() == null && mc.isWindowActive()
                && mc.mouseHandler.isMouseGrabbed() && !mc.isPaused();
    }

    static boolean freeLook() {
        // Look up the actual remappable vanilla mapping, including a mouse button binding.
        KeyMapping look = KeyMapping.get("key.flymetothemcoo.free_look");
        return look != null && look.isDown();
    }

    public boolean owns(FlightControlCapabilities caps) {
        return settings.enabled && camera != null && FlightController.supports(caps)
                && caps.instanceId().equals(owner);
    }

    public String assistance() { return assistance; }

    public boolean flying() {
        return camera != null && acceptsInput() && owns(FlyMeApi.currentControlCapabilities().orElse(null));
    }

    public boolean fixedPitchCamera() {
        if (VIEW_PITCH_LOCK == null || camera == null || !acceptsInput()) return false;
        var caps = FlyMeApi.currentControlCapabilities().orElse(null);
        return owns(caps) && "AIRPLANE".equals(caps.flightProfile());
    }

    public boolean capture(double delta, double dy) {
        if (camera == null) return false;
        var caps = FlyMeApi.currentControlCapabilities().orElse(null);
        if (!acceptsInput() || !owns(caps) || freeLook()) {
            dx = 0;
            interrupted = true;
            return false;
        }
        if (!interrupted && Double.isFinite(delta)) dx += delta;
        if (!interrupted && VIEW_PITCH != null && Double.isFinite(dy)
                && !"AIRPLANE".equals(caps.flightProfile())) {
            double direction = Minecraft.getInstance().options.invertMouseY().get() ? -1 : 1;
            viewPitch = (float) Math.clamp(viewPitch + direction * dy * 0.12, -75, 75);
        }
        return true;
    }

    @Override public boolean isActive(FlightSimContext ctx) {
        if (!settings.enabled || !acceptsInput()) return false;
        var caps = FlyMeApi.currentControlCapabilities().orElse(null);
        return FlightController.supports(caps) && caps.instanceId().equals(ctx.instanceId())
                && Float.isFinite(ctx.yaw()) && Float.isFinite(ctx.pitch()) && Float.isFinite(ctx.roll());
    }

    @Override public boolean sample(FlightSimContext ctx, VehicleInputSink sink) {
        if (!(sink instanceof AdvancedVehicleInputSink axes) || !isActive(ctx)) return false;
        var caps = FlyMeApi.currentControlCapabilities().orElse(null);
        if (!FlightController.supports(caps) || !caps.instanceId().equals(ctx.instanceId())) return false;
        if (owner != null && !owner.equals(ctx.instanceId())) onControlLost();
        var request = FlyMeApi.requestCameraOverride(AerobaticsClient.MOD_ID, ctx.instanceId(), CameraFollowOptions.FULL);
        if (request.isEmpty()) {
            onControlLost();
            return false;
        }
        camera = request.get();
        boolean submitted = false;
        try {
            boolean airplane = "AIRPLANE".equals(caps.flightProfile());
            applyCameraOffset(airplane);
            boolean observing = freeLook() || interrupted;
            interrupted = false;
            boolean rotor = ROTOR_AXES != null && FlightController.rotorAxes(caps);
            // A shallow mouse curve gives precise small corrections without reducing the
            // largest gestures. It runs before Controlify adds the analog heading input.
            double mouse = airplane ? dx * (0.75 + 0.25 * Math.min(Math.abs(dx) / 60, 1)) : dx;
            var keysDown = FlightController.Input.keys(keys[4].isDown(), keys[5].isDown(),
                    keys[0].isDown(), keys[1].isDown(), keys[2].isDown(), keys[3].isDown(),
                    observing ? 0 : mouse, observing);
            if (rotor) {
                keysDown = keysDown.withLateral(keys[AerobaticsClient.STRAFE_LEFT].isDown(),
                        keys[AerobaticsClient.STRAFE_RIGHT].isDown());
            }
            var input = keyboard.sample(keysDown, "HELICOPTER".equals(caps.flightProfile()));
            dx = 0;
            var params = settings.assist && !airplane
                    ? FlyMeApi.currentVehicleFlightParams().orElse(null) : null;
            input = PadInput.read(input, caps.yawRate(), settings.sensitivity);
            var f = controller.sample(ctx, caps, params, input, settings.assist,
                    settings.sensitivity, settings.response, settings.damping, settings.trim);
            if (rotor) {
                setRotorAxes(axes, f, input.lateral());
            } else {
                axes.setAxes(f.throttle(), f.yaw(), f.pitch(), f.roll(), false);
            }
            owner = ctx.instanceId();
            assistance = f.status();
            submitted = true;
            return true;
        } finally {
            if (!submitted) onControlLost();
        }
    }

    // Also called on focus loss or opening a screen before the next Fly sample.
    public void releaseIfInvalid() {
        if (camera != null && (!acceptsInput() || !owns(FlyMeApi.currentControlCapabilities().orElse(null)))) {
            onControlLost();
        }
    }

    @Override public void onControlLost() {
        CameraOverrideHandle previous = camera;
        camera = null;
        owner = assistance = null;
        dx = 0;
        viewPitch = 0;
        interrupted = false;
        controller.reset();
        keyboard.reset();
        if (previous != null) previous.close();
    }
}
