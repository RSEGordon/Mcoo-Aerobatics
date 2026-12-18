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
import dev.mcoo.aerobatics.control.ShipPilot;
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
    private final ShipPilot ship = new ShipPilot();
    private final KeyMapping[] star = AerobaticsClient.shipBindings();
    private final KeyMapping[] heli = AerobaticsClient.heliBindings();
    private final dev.mcoo.aerobatics.control.HeliPilot helicopter = new dev.mcoo.aerobatics.control.HeliPilot();
    private boolean heliActive;
    private net.minecraft.network.chat.Component heliLabel;
    record HeliPad(float lever,float pedals,float pitch,float roll,float lookX,float lookY,boolean hover,boolean fine,boolean level) {}
    static java.util.function.Supplier<HeliPad> heliSource = () -> null;
    private ShipPilot.Output cursor;
    private static final int LAND_HOLD = ShipPilot.CONFIRM_TICKS;
    private int landTicks;
    private boolean landing, descending;
    private boolean waitDriveRelease, waitBankRelease;
    private boolean fine;

    public void togglePrecision() {
        fine = !fine;
        waitDriveRelease |= star[0].isDown() || star[1].isDown();
        waitBankRelease |= star[2].isDown() || star[3].isDown();
    }
    private static final boolean SHIP_CAMERA = findCameraMethod("setShipLook",float.class,float.class) != null;
    private final PilotAxes pilotAxes = new PilotAxes();
    private final Settings settings;
    private final KeyMapping[] keys;
    private CameraOverrideHandle camera;
    private String owner;
    private String assistance;
    private double dx;
    private double dy;
    private float lookYaw, lookPitch;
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
        if (Settings.SPACESHIP.equals(caps.flightProfile()) || "HELICOPTER".equals(caps.flightProfile())) {
            var ids = new ArrayList<String>();
            for (var k : Settings.SPACESHIP.equals(caps.flightProfile()) ? star : heli) ids.add(k.getName());
            ids.add(keys[6].getName());
            ids.add(keys[7].getName());
            return ids;
        }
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
        if (acceptsInput() && owns(caps) && freeLook() && (heliActive || Settings.SPACESHIP.equals(caps.flightProfile()))) {
            dx = dy = 0;
            if (Double.isFinite(horizontal)) lookYaw = (float)Math.clamp(lookYaw + horizontal*settings.shipSensitivity,-160,160);
            if (Double.isFinite(vertical)) lookPitch = (float)Math.clamp(lookPitch - vertical*settings.shipSensitivity,-75,75);
            interrupted = true;
            return true;
        }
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
                && (!"HELICOPTER".equals(caps.flightProfile()) || FlightController.rotorAxes(caps) && FlyMeApi.collectiveAvailable())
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
                if (spaceship) {
                    setSpaceshipAxes(axes, neutral, 0, 0);
                    axes.retainShipFlight();
                }
                else if (rotor) axes.setCollectiveAxes(helicopter.collective(),0,0,0);
                else axes.setAxes(0, 0, 0, 0, false);
                submitted = true;
                return true;
            }
            boolean observing = freeLook() || interrupted;
            interrupted = false;
            if (spaceship) {
                sampleShip(ctx, caps, axes, observing);
                owner = ctx.instanceId();
                assistance = "MANUAL";
                submitted = true;
                return true;
            }
            cursor = null;
            if (rotor) {
                heliActive = true;
                sampleHeli(ctx,caps,axes,observing);
                owner=ctx.instanceId();
                submitted=true;
                return true;
            }
            // A shallow mouse curve gives precise small corrections without reducing the
            // largest gestures. It runs before Controlify adds the analog heading input.
            double mouse = airplane ? dx * (0.75 + 0.25 * Math.min(Math.abs(dx) / 60, 1)) : dx;
            var keysDown = FlightController.Input.keys(keys[4].isDown(), keys[5].isDown(),
                    keys[0].isDown(), keys[1].isDown(), keys[2].isDown(), keys[3].isDown(),
                    observing ? 0 : mouse, observing);
            double mousePitch = observing ? 0 : -dy;
            if (Minecraft.getInstance().options.invertMouseY().get()) mousePitch = -mousePitch;
            dx = dy = 0;
            var params = settings.assist && !airplane
                    ? FlyMeApi.currentVehicleFlightParams().orElse(null) : null;
            var pad = PadInput.current();
            var requested = pad == null ? keysDown
                    : pad.merge(keysDown, caps.yawRate(), settings.sensitivity, settings.stickCurve);
            var input = pilotAxes.sample(requested, keysDown, "HELICOPTER".equals(caps.flightProfile()));
            var f = controller.sample(ctx, caps, params, input, mousePitch, settings.assist,
                    settings.sensitivity, settings.response, settings.damping, settings.trim);
            axes.setAxes(f.throttle(), f.yaw(), f.pitch(), f.roll(), false);
            owner = ctx.instanceId();
            assistance = f.status();
            submitted = true;
            return true;
        } finally {
            if (!submitted) onControlLost();
        }
    }

    private void sampleHeli(FlightSimContext ctx, FlightControlCapabilities caps, AdvancedVehicleInputSink axes, boolean observing) {
        var pad=heliSource.get();
        float lever=Boolean.compare(heli[0].isDown(),heli[1].isDown());
        float pedals=Boolean.compare(heli[3].isDown(),heli[2].isDown());
        if (pad!=null) {
            if(lever==0) lever=pad.lever();
            if(pedals==0) pedals=pad.pedals();
        }
        var status=FlyMeApi.rotorStatus(ctx.instanceId()).orElse(null);
        if (observing) helicopter.clearMouse();
        var f=helicopter.sample(ctx,caps,status,settings,lever,pedals,
                pad==null?0:PadInput.shape(pad.pitch(),settings.stickCurve),pad==null?0:PadInput.shape(pad.roll(),settings.stickCurve),
                observing?0:dx,observing?0:dy,heli[4].isDown() || pad!=null && pad.hover(),
                heli[6].isDown() || pad!=null && pad.level(),heli[5].isDown() || pad!=null && pad.fine());
        dx=dy=0;
        if(!freeLook()) lookYaw=lookPitch=0;
        camera.setRotorLook(observing ? lookYaw : pad==null ? 0 : pad.lookX()*145,
                observing ? lookPitch : pad==null ? 0 : -pad.lookY()*65);
        axes.setCollectiveAxes(f.throttle(),f.yaw(),f.pitch(),f.roll());
        assistance=f.status();
        heliLabel=net.minecraft.network.chat.Component.translatable("mcoo_like_jagger.ui.heli_"+assistance);
    }

    private float pair(int plus, int minus, float analog) {
        boolean a = star[plus].isDown(), b = star[minus].isDown();
        return a || b ? Boolean.compare(a,b) : analog;
    }

    private void sampleShip(FlightSimContext ctx, FlightControlCapabilities caps, AdvancedVehicleInputSink axes, boolean observing) {
        var p = PadInput.current();
        float drive = pair(0,1,p == null ? 0 : p.longitudinal(0));
        float lift = pair(4,5,p == null ? 0 : p.vertical());
        float bank = pair(3,2,p == null ? 0 : p.right()-p.left());
        float slide = p == null ? 0 : p.lateralRight()-p.lateralLeft();
        var extra = p == null ? ShipView.IDLE : viewSource.get();
        waitDriveRelease = (fine || waitDriveRelease) && (star[0].isDown() || star[1].isDown());
        waitBankRelease = (fine || waitBankRelease) && (star[2].isDown() || star[3].isDown());
        float fineX = extra.slide(), fineY = extra.lift();
        if (fine && (waitDriveRelease || waitBankRelease)) {
            float x = pair(3,2,0), y = pair(0,1,0);
            float scale = .35f / (float)Math.max(1,Math.hypot(x,y));
            fineX = x*scale;
            fineY = y*scale;
        }
        if (waitDriveRelease) drive = 0;
        if (waitBankRelease) bank = 0;
        if (lift == 0) lift = fineY;
        if (slide == 0) slide = fineX;
        boolean boost = !ctx.onGround() && (star[6].isDown() || extra.boost()) && drive >= 0;
        if (ctx.onGround()) slide = 0;
        boolean first = Minecraft.getInstance().options.getCameraType().isFirstPerson();
        float tilt = p == null ? 0 : PadInput.shape(p.down()-p.up(),settings.stickCurve);
        float turn = p == null ? 0 : p.yaw(settings.stickCurve);
        double speed = Math.sqrt(ctx.velocityX()*ctx.velocityX()+ctx.velocityY()*ctx.velocityY()+ctx.velocityZ()*ctx.velocityZ())*20;
        boolean rise = star[4].isDown() || p != null && p.increase() > .05f || fineY > .05f;
        double agl = Double.NaN;
        double upY = Math.cos(Math.toRadians(ctx.pitch())) * Math.cos(Math.toRadians(ctx.roll()));
        if (!ctx.onGround() && !rise && settings.landingHeight > 0
                && (landing || lift < -.5f && upY >= Math.cos(Math.toRadians(30)))) {
            var params = FlyMeApi.currentVehicleFlightParams().orElse(null);
            if (params != null && ctx.instanceId().equals(params.instanceId())) agl = params.agl();
        }
        if (!Double.isFinite(agl) || agl < 0 || agl > settings.landingHeight + (landing ? 2 : 0)) {
            if (landing) ship.reset();
            landing = descending = false;
            landTicks = 0;
        } else if (!landing && ++landTicks >= LAND_HOLD) {
            landing = true;
            ship.reset();
        }
        if (landing) {
            var attitude = FlightController.levelBody(ctx,caps,0,0,0);
            boolean level = upY > Math.cos(Math.toRadians(1))
                    && Math.abs(attitude.pitch()) < .25f && Math.abs(attitude.roll()) < .25f;
            float sink = ship.landingLift(agl,level,Math.hypot(ctx.velocityX(),ctx.velocityZ())*20,ctx.velocityY()*20);
            descending = sink < 0;
            cursor = new ShipPilot.Output(0,sink,0,attitude.pitch(),attitude.roll(),0,0,0,0);
            slide = 0;
            boost = false;
        } else {
            if (landTicks > 0) lift = Math.max(lift, -(float)Math.clamp(agl * .05, .04, .12));
            cursor = ship.sample(ctx.onGround(),ctx.roll(),ctx.pitch(),drive,lift,turn,tilt,bank,
                    dx*settings.shipSensitivity, dy*settings.shipSensitivity*(settings.shipTether || Minecraft.getInstance().options.invertMouseY().get()?1:-1),
                    settings.shipTether,settings.shipLevel,boost,observing,speed);
        }
        dx = dy = 0;
        setSpaceshipAxes(axes,new FlightController.Frame(cursor.lift(),cursor.yaw(),cursor.pitch(),cursor.roll(),"MANUAL"),cursor.drive(),slide);
        if (!descending) axes.retainShipFlight();
        axes.setShipProgram(ship.program(landTicks,descending,agl));
        if (SHIP_CAMERA) {
            if (boost && cursor.drive() > 0) axes.boostSpaceship();
            float x = extra.x(), y = extra.y();
            boolean looking = Math.hypot(x,y) > .08;
            float kick = ship.cameraKick() * (first ? .55f : 1f);
            if (!freeLook()) lookYaw = lookPitch = 0;
            camera.setShipLook(observing ? lookYaw : looking ? x*145 : 0,
                    observing ? lookPitch : looking ? y*65 : kick + (first ? 0 : cursor.lagY()));
            camera.setThirdPersonOffset((float)settings.cameraRight,(float)settings.cameraUp,
                    (float)settings.cameraDistance + cursor.distance());
        }
    }

    public record ShipView(float x,float y,boolean boost,float slide,float lift) {
        public static final ShipView IDLE = new ShipView(0,0,false,0,0);
    }
    static java.util.function.Supplier<ShipView> viewSource = () -> ShipView.IDLE;

    public void drawShipHud(net.minecraft.client.gui.GuiGraphicsExtractor gui) {
        if (heliActive && settings.heliHud && heliLabel!=null && flying()) {
            gui.centeredText(Minecraft.getInstance().font,heliLabel,gui.guiWidth()/2,gui.guiHeight()-62,0xff91ffe2);
            return;
        }
        if (cursor == null || !flying() || freeLook()) return;
        // Vanilla draws its 15x15 crosshair at ((w-15)/2, (h-15)/2) with the '+' centered at (+7, +7).
        int cx=(gui.guiWidth()-15)/2+7, cy=(gui.guiHeight()-15)/2+7, radius=Math.min(55,cy/3);
        int launch = ship.takeoffTicks();
        if (launch > 0 || landTicks > 0 || fine) {
            String key = launch > 0 ? (launch == LAND_HOLD ? "launch" : "launch_hold")
                    : landing ? (descending ? "landing_down" : ship.settling() ? "landing_hold" : "landing_brake")
                    : landTicks > 0 ? "landing_confirm" : "precision";
            var font = Minecraft.getInstance().font;
            var label = net.minecraft.network.chat.Component.translatable("mcoo_like_jagger.ui." + key);
            int progress = Math.max(launch,landTicks);
            int y = gui.guiHeight()-62;
            int left = gui.guiWidth()/2 - font.width(label)/2 + (progress > 0 ? 8 : 0);
            if (progress > 0) arc(gui,left-11,y+4,5,-90,360*progress/LAND_HOLD,0xff91ffe2);
            gui.text(font,label,left,y,0xff91ffe2);
        }
        if (!settings.shipHud || !settings.shipTether || landing || launch > 0) return;
        int x=Math.round(cursor.pullX()*radius), y=Math.round(cursor.pullY()*radius);
        int len=(int)Math.hypot(x,y);
        symmetricCorners(gui,cx,cy,8,26,38,0xdde8fbff);
        if (len>5) symmetricBrackets(gui,cx,cy,radius,8,0x9974d9ea);
        for(int i=10;i<len-5;i++) {
            int u=cx+Math.round((float)x*i/len), v=cy+Math.round((float)y*i/len);
            gui.fill(u,v,u+1,v+1,((70+170*i/len)<<24)|0x73eaff);
        }
        if(len>2) arc(gui,cx+x,cy+y,4,0,360,0xff79efff);
    }

    private static int symRound(double value) {
        return (int)Math.copySign(Math.floor(Math.abs(value)+.5), value);
    }

    /** Draw four quadrant arcs with exact mirror symmetry around (cx, cy). */
    private static void symmetricCorners(net.minecraft.client.gui.GuiGraphicsExtractor gui,int cx,int cy,int r,int start,int span,int color) {
        int steps=Math.max(1,(int)Math.ceil(Math.toRadians(span)*r));
        int[] xs=new int[steps+1], ys=new int[steps+1];
        for(int i=0;i<=steps;i++) {
            double a=Math.toRadians(start+(double)span*i/steps);
            xs[i]=symRound(r*Math.cos(a));
            ys[i]=symRound(r*Math.sin(a));
        }
        // Symmetric outward backing first so bright pixels are never clipped and the centroid stays exact.
        for(int i=0;i<=steps;i++) {
            int dx=xs[i], dy=ys[i], ox=dx>=dy?dx+1:dx, oy=dy>dx?dy+1:dy;
            dot(gui,cx+ox,cy+oy,0x8004212b); dot(gui,cx-ox,cy+oy,0x8004212b);
            dot(gui,cx+ox,cy-oy,0x8004212b); dot(gui,cx-ox,cy-oy,0x8004212b);
        }
        for(int i=0;i<=steps;i++) {
            int dx=xs[i], dy=ys[i];
            dot(gui,cx+dx,cy+dy,color); dot(gui,cx-dx,cy+dy,color);
            dot(gui,cx+dx,cy-dy,color); dot(gui,cx-dx,cy-dy,color);
        }
    }

    /** Draw four cardinal outer brackets with exact mirror symmetry around (cx, cy). */
    private static void symmetricBrackets(net.minecraft.client.gui.GuiGraphicsExtractor gui,int cx,int cy,int r,int halfAngle,int color) {
        int steps=Math.max(1,(int)Math.ceil(Math.toRadians(halfAngle)*r));
        int[] major=new int[steps+1], minor=new int[steps+1];
        for(int i=0;i<=steps;i++) {
            double a=Math.toRadians((double)halfAngle*i/steps);
            major[i]=symRound(r*Math.cos(a));
            minor[i]=symRound(r*Math.sin(a));
        }
        for(int i=0;i<=steps;i++) {
            int m=major[i]+1, n=minor[i];
            dot(gui,cx+m,cy+n,0x8004212b); dot(gui,cx-m,cy+n,0x8004212b);
            dot(gui,cx+n,cy+m,0x8004212b); dot(gui,cx+n,cy-m,0x8004212b);
            if (n!=0) {
                dot(gui,cx+m,cy-n,0x8004212b); dot(gui,cx-m,cy-n,0x8004212b);
                dot(gui,cx-n,cy+m,0x8004212b); dot(gui,cx-n,cy-m,0x8004212b);
            }
        }
        for(int i=0;i<=steps;i++) {
            int m=major[i], n=minor[i];
            dot(gui,cx+m,cy+n,color); dot(gui,cx-m,cy+n,color);
            dot(gui,cx+n,cy+m,color); dot(gui,cx+n,cy-m,color);
            if (n!=0) {
                dot(gui,cx+m,cy-n,color); dot(gui,cx-m,cy-n,color);
                dot(gui,cx-n,cy+m,color); dot(gui,cx-n,cy-m,color);
            }
        }
    }

    private static void dot(net.minecraft.client.gui.GuiGraphicsExtractor gui,int x,int y,int color) {
        gui.fill(x,y,x+1,y+1,color);
    }

    private static void arc(net.minecraft.client.gui.GuiGraphicsExtractor gui,int x,int y,int r,int start,int span,int color) {
        int steps=Math.max(1,(int)Math.ceil(Math.toRadians(span)*r));
        for(int i=0;i<=steps;i++) {
            double a=Math.toRadians(start+(double)span*i/steps);
            int u=x+symRound(r*Math.cos(a)), v=y+symRound(r*Math.sin(a));
            gui.fill(u,v+1,u+1,v+2,0x8004212b);
            gui.fill(u,v,u+1,v+1,color);
        }
    }

    public void suspendInput() {
        lookYaw = lookPitch = 0;
        fine = false;
        landing = descending = false;
        landTicks = 0;
        ship.reset();
        cursor = null;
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

    @Override public void onShipThrottleCut(boolean forward) {
        ship.cutThrottle(forward);
    }

    @Override public void onControlLost() {
        heliActive=false;
        heliLabel=null;
        helicopter.reset();
        lookYaw = lookPitch = 0;
        fine = waitDriveRelease = waitBankRelease = false;
        landing = descending = false;
        landTicks = 0;
        ship.reset();
        cursor = null;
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
