package dev.mcoo.aerobatics.config;

import java.nio.file.Files;
import java.nio.file.Path;

public final class SettingsTest {
    public static void main(String[] args) throws Exception {
        Path path = Files.createTempDirectory("aero-settings").resolve("config.json");
        Settings s = Settings.load(path);
        assert !s.enabled && s.assist;
        assert s.enabledFor("SPACESHIP") && !s.enabledFor("HELICOPTER");
        assert s.stickCurve == 0;
        assert s.cameraRight == 0 && s.cameraUp == 0 && s.cameraDistance == 0;
        s.enabled = true;
        s.setEnabledFor("SPACESHIP", false);
        s.assist = false;
        s.trim = -3.5;
        s.damping = Double.NaN;
        s.stickCurve = .65;
        s.cameraRight = -1.5;
        s.cameraUp = 20;
        s.cameraDistance = 3.2;
        s.save(path);
        s = Settings.load(path);
        assert s.enabled && !s.assist && s.trim == -3.5 && s.damping == .45;
        assert !s.enabledFor("SPACESHIP") && !s.enabledFor("HELICOPTER");
        s.setEnabledFor("HELICOPTER",true);
        s.heliStep=.02;
        s.groundGear=-.35;
        s.groundDrift=.85;
        s.groundBrake=.65;
        s.groundSuspension=99;
        s.groundSteering=Double.NaN;
        s.setEnabledFor("AIRPLANE",false);
        s.save(path);
        s=Settings.load(path);
        assert s.enabledFor("HELICOPTER") && !s.enabledFor("AIRPLANE") && s.heliStep==.02;
        assert s.groundGear==-.35 && s.groundDrift==.85 && s.groundBrake==.65 && s.groundSuspension==1 && s.groundSteering==0;
        assert s.stickCurve == .65;
        assert s.cameraRight == -1.5 && s.cameraUp == 8 && s.cameraDistance == 3.2;
        Files.writeString(path, "{\"sensitivity\":-2,\"response\":42,\"trim\":-99}");
        s = Settings.load(path);
        assert !s.enabled && s.assist && s.sensitivity == .01 && s.response == .30 && s.trim == -15;
        assert s.enabledFor("SPACESHIP");
        assert s.stickCurve == 0;
        assert s.cameraRight == 0 && s.cameraUp == 0 && s.cameraDistance == 0;
        Files.writeString(path, "{\"stickCurve\":-99}");
        assert Settings.load(path).stickCurve == -1;
        Files.writeString(path, "{bad");
        assert !Settings.load(path).enabled;
        Files.delete(path);
        Files.delete(path.getParent());
        System.out.println("Settings defaults, persistence, bounds and invalid input passed");
    }
}
