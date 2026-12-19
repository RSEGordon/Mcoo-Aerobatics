package dev.mcoo.aerobatics.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.annotations.SerializedName;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.slf4j.LoggerFactory;

public final class Settings {
    public static final String SPACESHIP = "SPACESHIP";
    public static final double CAMERA_SIDE_LIMIT = 8;
    public static final double CAMERA_DISTANCE_LIMIT = 16;
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    public boolean enabled;
    public boolean heliEnabled, heliHud = true;
    public static final double HELI_PITCH=.15, HELI_ROLL=.17, HELI_STEP=.030;
    public double heliPitch=HELI_PITCH, heliRoll=HELI_ROLL, heliResponse=.44, heliStep=HELI_STEP;
    public boolean groundEnabled;
    public boolean driftCamera = true;
    public boolean counterAssist = true;
    public double groundCurve;
    public double groundGear, groundDrift, groundBrake, groundSuspension, groundSteering;
    public double groundRight, groundUp, groundDistance;
    @SerializedName(value = "spaceshipEnabled", alternate = {"dropletEnabled"})
    public boolean spaceshipEnabled = true;
    public boolean shipTether = true, shipLevel = true, shipHud = true;
    public double shipSensitivity = .15;
    public double landingHeight = 10;
    public boolean assist = true;
    public double sensitivity = 0.15;
    public double response = 0.16;
    public double damping = 0.45;
    public double trim;
    public double stickCurve;
    public double cameraRight;
    public double cameraUp;
    public double cameraDistance;

    public boolean enabledFor(String profile) {
        if ("HELICOPTER".equals(profile)) return heliEnabled;
        return SPACESHIP.equals(profile) ? spaceshipEnabled : enabled;
    }

    public void setEnabledFor(String profile, boolean value) {
        if ("HELICOPTER".equals(profile)) { heliEnabled=value; return; }
        if (SPACESHIP.equals(profile)) spaceshipEnabled = value;
        else enabled = value;
    }

    public static Settings load(Path path) {
        if (Files.exists(path)) {
            try (var in = Files.newBufferedReader(path)) {
                Settings result = JSON.fromJson(in, Settings.class);
                if (result != null) {
                    result.validate();
                    return result;
                }
            } catch (IOException | JsonParseException ex) {
                LoggerFactory.getLogger(Settings.class).warn("Cannot load {}, using defaults", path, ex);
            }
        }
        return new Settings();
    }

    private static double bound(double v, double min, double max, double fallback) {
        return Double.isFinite(v) ? Math.clamp(v, min, max) : fallback;
    }

    private void validate() {
        heliPitch=bound(heliPitch,.01,.5,HELI_PITCH);
        heliRoll=bound(heliRoll,.01,.5,HELI_ROLL);
        heliResponse=bound(heliResponse,.15,.85,.44);
        heliStep=bound(heliStep,.005,.05,HELI_STEP);
        shipSensitivity = bound(shipSensitivity,.01,1,.15);
        landingHeight = Math.round(bound(landingHeight,0,32,10));
        groundCurve = bound(groundCurve, -1, 1, 0);
        groundGear = bound(groundGear, -1, 1, 0);
        groundDrift = bound(groundDrift, -1, 1, 0);
        groundBrake = bound(groundBrake, -1, 1, 0);
        groundSuspension = bound(groundSuspension, -1, 1, 0);
        groundSteering = bound(groundSteering, -1, 1, 0);
        groundRight = bound(groundRight, -CAMERA_SIDE_LIMIT, CAMERA_SIDE_LIMIT, 0);
        groundUp = bound(groundUp, -CAMERA_SIDE_LIMIT, CAMERA_SIDE_LIMIT, 0);
        groundDistance = bound(groundDistance, -CAMERA_DISTANCE_LIMIT, CAMERA_DISTANCE_LIMIT, 0);
        sensitivity = bound(sensitivity, .01, 1, .15);
        response = bound(response, .05, .30, .16);
        damping = bound(damping, .10, .85, .45);
        trim = bound(trim, -15, 15, 0);
        stickCurve = bound(stickCurve, -1, 1, 0);
        cameraRight = bound(cameraRight, -CAMERA_SIDE_LIMIT, CAMERA_SIDE_LIMIT, 0);
        cameraUp = bound(cameraUp, -CAMERA_SIDE_LIMIT, CAMERA_SIDE_LIMIT, 0);
        cameraDistance = bound(cameraDistance, -CAMERA_DISTANCE_LIMIT, CAMERA_DISTANCE_LIMIT, 0);
    }

    public void save(Path path) throws IOException {
        validate();
        Files.createDirectories(path.toAbsolutePath().getParent());
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.writeString(tmp, JSON.toJson(this));
        try {
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
