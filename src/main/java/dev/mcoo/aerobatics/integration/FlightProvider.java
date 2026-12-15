package dev.mcoo.aerobatics.integration;

import com.mojang.blaze3d.platform.InputConstants;
import dev.flymetothemcoo.api.AdvancedVehicleInputSink;
import dev.flymetothemcoo.api.CameraFollowOptions;
import dev.flymetothemcoo.api.CameraOverrideHandle;
import dev.flymetothemcoo.api.FlightControlCapabilities;
import dev.flymetothemcoo.api.FlightSimContext;
import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.IndependentFlightSimControlProvider;
import dev.flymetothemcoo.api.VehicleInputSink;
import dev.flymetothemcoo.api.VehicleAttitude;
import dev.mcoo.aerobatics.AerobaticsClient;
import dev.mcoo.aerobatics.config.Settings;
import dev.mcoo.aerobatics.control.FlightController;
import dev.mcoo.aerobatics.input.PadInput;
import dev.mcoo.aerobatics.input.PilotAxes;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public final class FlightProvider implements IndependentFlightSimControlProvider {
    private static final MethodHandle CAMERA_OFFSET = findCameraMethod("setThirdPersonOffset",
            float.class, float.class, float.class);
    private static final MethodHandle VIEW_PITCH = findCameraMethod("setViewPitchOffset", float.class);
    private static final MethodHandle VIEW_PITCH_LOCK = findCameraMethod("setViewPitchLocked", boolean.class);
    private static final MethodHandle ROTOR_AXES = findExtendedInput("setRotorAxes", 5);
    private static final MethodHandle SPACESHIP_AXES = findExtendedInput("setSpaceshipAxes", 6);
    private final FlightController controller = new FlightController();
    private final PilotAxes pilotAxes = new PilotAxes();
    private final Settings settings;
    private final KeyMapping[] keys;
    private CameraOverrideHandle camera;
    private String owner;
    private String assistance;
    private double dx;
    private double dy;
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

    private static MethodHandle findExtendedInput(String name, int axisCount) {
        try {
            Class<?>[] axes = new Class<?>[axisCount];
            Arrays.fill(axes, float.class);
            return MethodHandles.publicLookup().findVirtual(AdvancedVehicleInputSink.class, name,
                    MethodType.methodType(void.class, axes));
        } catch (NoSuchMethodException | IllegalAccessException ignored) {
            return null;
        }
    }

    private static void setExtendedAxes(MethodHandle channel, AdvancedVehicleInputSink axes,
                                        FlightController.Frame frame, float extra) {
        try {
            channel.invokeExact(axes, frame.throttle(), frame.yaw(), frame.pitch(), frame.roll(), extra);
        } catch (RuntimeException | Error ex) {
            throw ex;
        } catch (Throwable ex) {
            throw new IllegalStateException("Cannot submit extended flight input", ex);
        }
    }

    private static void setSpaceshipAxes(AdvancedVehicleInputSink axes, FlightController.Frame frame,
                                         float longitudinal, float strafe) {
        try {
            SPACESHIP_AXES.invokeExact(axes, frame.throttle(), frame.yaw(), frame.pitch(), frame.roll(),
                    longitudinal, strafe);
        } catch (RuntimeException | Error ex) {
            throw ex;
        } catch (Throwable ex) {
            throw new IllegalStateException("Cannot submit spaceship control", ex);
        }
    }

    public static boolean supportsCameraOffset() {
        return CAMERA_OFFSET != null;
    }

    private void applyCameraOffset() {
        try {
            // A declined optional position adjustment does not affect flight arbitration.
            if (CAMERA_OFFSET != null) {
                CAMERA_OFFSET.invokeExact(camera, (float) settings.cameraRight,
                        (float) settings.cameraUp, (float) settings.cameraDistance);
            }
            if (VIEW_PITCH != null) VIEW_PITCH.invokeExact(camera, 0f);
            if (VIEW_PITCH_LOCK != null) VIEW_PITCH_LOCK.invokeExact(camera, true);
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

    private boolean keepsCameraInMenu(FlightControlCapabilities caps) {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.isWindowActive() && owns(caps)
                && (mc.gui.screen() != null || mc.gui.overlay() != null || mc.isPaused());
    }

    public boolean freezesCameraInPausedGame(Minecraft client) {
        return camera != null && client.isPaused()
                && keepsCameraInMenu(FlyMeApi.currentControlCapabilities().orElse(null));
    }

    public static boolean freeLook() {
        // Look up the actual remappable vanilla mapping, including a mouse button binding.
        KeyMapping look = KeyMapping.get("key.flymetothemcoo.free_look");
        return look != null && look.isDown();
    }

    public boolean owns(FlightControlCapabilities caps) {
        return camera != null && FlightController.supports(caps) && settings.enabledFor(caps.flightProfile())
                && caps.instanceId().equals(owner);
    }

    public String assistance() { return assistance; }

    public boolean flying() {
        return camera != null && acceptsInput() && owns(FlyMeApi.currentControlCapabilities().orElse(null));
    }

    public boolean spaceshipPiloting() {
        return SPACESHIP_AXES != null && acceptsInput() && FlyMeApi.currentControlCapabilities()
                .filter(caps -> caps.independentAxes() && Settings.SPACESHIP.equals(caps.flightProfile()))
                .isPresent();
    }

    // Called by newer Fly builds while the native spaceship controller owns the vehicle.
    public float[] spaceshipTravelInput() {
        PadInput pad = PadInput.current();
        return pad == null ? null : new float[] {pad.vertical(), pad.yaw(settings.stickCurve),
                pad.longitudinal(settings.stickCurve)};
    }

    public List<String> priorityKeyMappings() {
        if (camera == null || !acceptsInput()) return List.of();
        var caps = FlyMeApi.currentControlCapabilities().orElse(null);
        if (!owns(caps)) return List.of();
        int count = hasStrafe(caps) ? keys.length : AerobaticsClient.STRAFE_LEFT;
        var names = new ArrayList<String>(count);
        for (int i = 0; i < count; i++) names.add(keys[i].getName());
        return names;
    }

    private static boolean hasStrafe(FlightControlCapabilities caps) {
        return Settings.SPACESHIP.equals(caps.flightProfile())
                || ROTOR_AXES != null && FlightController.rotorAxes(caps);
    }

    public List<KeyMapping> priorityKeys(InputConstants.Key key) {
        if (key.equals(InputConstants.UNKNOWN) || camera == null || !acceptsInput()) return List.of();
        var caps = FlyMeApi.currentControlCapabilities().orElse(null);
        if (!owns(caps)) return List.of();
        var flight = new ArrayList<KeyMapping>(2);
        // Keep safety and camera shortcuts usable even after players rebind them.
        var dismount = KeyMapping.get("key.flymetothemcoo.dismount");
        var look = KeyMapping.get("key.flymetothemcoo.free_look");
        if (dismount != null && dismount.matches(key)) flight.add(dismount);
        if (look != null && look.matches(key)) flight.add(look);
        boolean strafe = hasStrafe(caps);
        for (int i = 0; i < keys.length; i++) {
            if (!strafe && i >= AerobaticsClient.STRAFE_LEFT) break;
            if (keys[i].matches(key)) flight.add(keys[i]);
        }
        return flight;
    }

    public boolean fixedPitchCamera() {
        if (VIEW_PITCH_LOCK == null || camera == null || !acceptsInput()) return false;
        return owns(FlyMeApi.currentControlCapabilities().orElse(null));
    }

    public VehicleAttitude cameraAttitude() {
        if (camera == null || owner == null) return null;
        var pose = FlyMeApi.currentVehicleAttitude().orElse(null);
        return pose != null && pose.localPlayerPiloting() && owner.equals(pose.instanceId())
                && settings.enabledFor(pose.flightProfile())
                && Float.isFinite(pose.yaw()) ? pose : null;
    }

    public boolean capture(double horizontal, double vertical) {
        if (camera == null) return false;
        var caps = FlyMeApi.currentControlCapabilities().orElse(null);
        if (!acceptsInput() || !owns(caps) || freeLook()) {
            dx = dy = 0;
            interrupted = true;
            return false;
        }
        if (!interrupted) {
            if (Double.isFinite(horizontal)) dx += horizontal;
            if (Double.isFinite(vertical)) dy += vertical;
        }
        return true;
    }

    @Override public boolean isActive(FlightSimContext ctx) {
        var caps = FlyMeApi.currentControlCapabilities().orElse(null);
        return (acceptsInput() || keepsCameraInMenu(caps))
                && FlightController.supports(caps) && caps.instanceId().equals(ctx.instanceId())
                && settings.enabledFor(caps.flightProfile())
                && (!Settings.SPACESHIP.equals(caps.flightProfile()) || SPACESHIP_AXES != null)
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
            boolean spaceship = Settings.SPACESHIP.equals(caps.flightProfile());
            applyCameraOffset();
            boolean rotor = ROTOR_AXES != null && FlightController.rotorAxes(caps);
            if (!acceptsInput()) {
                suspendInput();
                var neutral = new FlightController.Frame(0, 0, 0, 0, assistance);
                if (spaceship) setSpaceshipAxes(axes, neutral, 0, 0);
                else if (rotor) setExtendedAxes(ROTOR_AXES, axes, neutral, 0);
                else axes.setAxes(0, 0, 0, 0, false);
                submitted = true;
                return true;
            }
            boolean observing = freeLook() || interrupted;
            interrupted = false;
            // A shallow mouse curve gives precise small corrections without reducing the
            // largest gestures. It runs before Controlify adds the analog heading input.
            double mouse = airplane ? dx * (0.75 + 0.25 * Math.min(Math.abs(dx) / 60, 1)) : dx;
            var keysDown = FlightController.Input.keys(keys[4].isDown(), keys[5].isDown(),
                    !spaceship && keys[0].isDown(), !spaceship && keys[1].isDown(), keys[2].isDown(), keys[3].isDown(),
                    observing ? 0 : mouse, observing);
            if (rotor || spaceship) {
                keysDown = keysDown.withLateral(keys[AerobaticsClient.STRAFE_LEFT].isDown(),
                        keys[AerobaticsClient.STRAFE_RIGHT].isDown());
            }
            double mousePitch = observing ? 0 : -dy;
            if (Minecraft.getInstance().options.invertMouseY().get()) mousePitch = -mousePitch;
            dx = dy = 0;
            var params = settings.assist && !airplane && !spaceship
                    ? FlyMeApi.currentVehicleFlightParams().orElse(null) : null;
            var pad = PadInput.current();
            var requested = pad == null ? keysDown
                    : pad.merge(keysDown, caps.yawRate(), settings.sensitivity, settings.stickCurve);
            // The ship's default shoulder controls request full roll like the airplane's A/D.
            var input = pilotAxes.sample(requested, keysDown, "HELICOPTER".equals(caps.flightProfile()), spaceship);
            var f = controller.sample(ctx, caps, params, input, mousePitch, settings.assist,
                    settings.sensitivity, settings.response, settings.damping, settings.trim);
            if (spaceship) {
                boolean forward = keys[0].isDown(), backward = keys[1].isDown();
                float travel = forward || backward || pad == null ? Boolean.compare(forward, backward)
                        : pad.longitudinal(settings.stickCurve);
                setSpaceshipAxes(axes, f, travel, input.lateral());
            } else if (rotor) {
                setExtendedAxes(ROTOR_AXES, axes, f, input.lateral());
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

    public void suspendInput() {
        dx = dy = 0;
        interrupted = true;
        controller.reset();
        pilotAxes.reset();
    }

    // A focused menu may keep the existing lease, but cannot start a new one.
    public void releaseIfInvalid() {
        if (camera == null) return;
        var caps = FlyMeApi.currentControlCapabilities().orElse(null);
        if (!owns(caps) || (!acceptsInput() && !keepsCameraInMenu(caps))) {
            onControlLost();
        }
    }

    @Override public void onControlLost() {
        CameraOverrideHandle previous = camera;
        camera = null;
        owner = assistance = null;
        dx = dy = 0;
        interrupted = false;
        controller.reset();
        pilotAxes.reset();
        if (previous != null) previous.close();
    }
}
