package dev.mcoo.aerobatics.config;

import java.nio.file.Files;
import java.nio.file.Path;

public final class SettingsTest {
    public static void main(String[] args) throws Exception {
        Path path = Files.createTempDirectory("aero-settings").resolve("config.json");
        Settings s = Settings.load(path);
        assert !s.enabled && s.assist;
        assert s.cameraRight == 0 && s.cameraUp == 0 && s.cameraDistance == 0;
        s.enabled = true;
        s.assist = false;
        s.trim = -3.5;
        s.damping = Double.NaN;
        s.cameraRight = -1.5;
        s.cameraUp = 20;
        s.cameraDistance = 3.2;
        s.save(path);
        s = Settings.load(path);
        assert s.enabled && !s.assist && s.trim == -3.5 && s.damping == .45;
        assert s.cameraRight == -1.5 && s.cameraUp == 8 && s.cameraDistance == 3.2;
        Files.writeString(path, "{\"sensitivity\":-2,\"response\":42,\"trim\":-99}");
        s = Settings.load(path);
        assert !s.enabled && s.assist && s.sensitivity == .01 && s.response == .30 && s.trim == -15;
        assert s.cameraRight == 0 && s.cameraUp == 0 && s.cameraDistance == 0;
        Files.writeString(path, "{bad");
        assert !Settings.load(path).enabled;
        Files.delete(path);
        Files.delete(path.getParent());
        System.out.println("Settings defaults, persistence, bounds and invalid input passed");
    }
}
