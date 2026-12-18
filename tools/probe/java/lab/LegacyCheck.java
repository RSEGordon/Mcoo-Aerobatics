package lab;

import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.VehicleAttitude;
import dev.mcoo.aerobatics.AerobaticsClient;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;

/** Pair of throwaway clients. Only Guest links the API 1.1 or Aerobatics classes. */
final class LegacyCheck {
    private static final Path EXCHANGE = Path.of(System.getProperty("lab.exchange"));
    private static final String LOOPBACK = "127.0.0.1";
    private static final boolean BASELINE = System.getProperty("lab.profile").startsWith("baseline_");
    private static final String SPAWN =
            "execute as AeroGuest at @s run flymetothemcoo proxy def \"aerobatics:airplane\"";
    private static boolean spawned;
    private static boolean helicopterSpawned;

    private LegacyCheck() {}

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static void verifyRun(boolean guest) {
        check(EXCHANGE.isAbsolute() && Files.isDirectory(EXCHANGE)
                && Files.isRegularFile(Path.of(".aero-test-only")), "Missing legacy test directory");
        FabricLoader loader = FabricLoader.getInstance();
        String version = loader.getModContainer("flymetothemcoo").orElseThrow()
                .getMetadata().getVersion().getFriendlyString();
        System.out.println("[LAB] legacy " + (guest ? "guest" : "host") + " Fly=" + version);
        String expected = BASELINE
                ? "26.37.69+26.2.aerobatics.2" + (guest ? ".camera.1" : "")
                : (guest ? "26.37.69+26.2" : "26.35.67+26.2");
        check(version.equals(expected)
                && loader.isModLoaded("mcoo_like_jagger") == guest, "Unexpected legacy mod combination");
    }

    private static void signal(String file, String value) {
        try {
            Path temp = EXCHANGE.resolve(file + ".tmp");
            Files.writeString(temp, value, StandardOpenOption.CREATE_NEW);
            Files.move(temp, EXCHANGE.resolve(file));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(String file) {
        try {
            return Files.readString(EXCHANGE.resolve(file)).strip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static boolean host(Minecraft mc, int t) {
        IntegratedServer server = mc.getSingleplayerServer();
        check(server != null && !server.isPublished(), "Expected a private integrated test world");
        if (t == 0) {
            verifyRun(false);
            check(Boolean.getBoolean("flymetothemcoo.devHooks"), "Legacy test requires Fly devHooks");
            check(!Files.exists(EXCHANGE.resolve("port.txt")), "Use a new exchange directory");
            int port = server.submit(() -> listen(server)).orTimeout(8, TimeUnit.SECONDS).join();
            System.out.println("[LAB] legacy listening on " + LOOPBACK + ":" + port);
            signal("port.txt", Integer.toString(port));
        }
        if (Files.isRegularFile(EXCHANGE.resolve("done.txt"))) {
            check(spawned && "PASS".equals(read("done.txt")), "Legacy guest failed");
            System.out.println("[LAB] paired guest passed");
            return true;
        }
        check(t < 1600, "Legacy guest timeout");
        if (!spawned && Files.isRegularFile(EXCHANGE.resolve("ready.txt"))) {
            server.submit(() -> {
                // The established session remains alive. Stop accepting new TCP sessions now.
                server.getConnection().stopTcpServerListener();
                check(server.getPlayerList().getPlayerByName("AeroGuest") != null, "Missing AeroGuest");
                if (BASELINE) server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
                        "execute as AeroGuest at @s run tp @s 0 115 0 0 0");
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), SPAWN);
            }).orTimeout(8, TimeUnit.SECONDS).join();
            spawned = true;
            System.out.println("[LAB] legacy listener closed, issued " + SPAWN);
        }
        if (BASELINE && !helicopterSpawned && Files.isRegularFile(EXCHANGE.resolve("helicopter.txt"))) {
            server.submit(() -> {
                var source = server.createCommandSourceStack();
                server.getCommands().performPrefixedCommand(source,
                        "execute as AeroGuest at @s run flymetothemcoo proxy def aerobatics:helicopter");
            }).orTimeout(8, TimeUnit.SECONDS).join();
            helicopterSpawned = true;
        }
        return false;
    }

    private static int listen(IntegratedServer server) {
        try {
            InetAddress address = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
            int port;
            try (ServerSocket candidate = new ServerSocket(0, 1, address)) {
                port = candidate.getLocalPort();
            }
            // Only this offline fixture. Do not call publishServer, which also starts LAN discovery.
            server.setUsesAuthentication(false);
            server.getConnection().startTcpServerListener(address, port);
            return port; // On bind failure no port is handed to the other process.
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void connect(Minecraft mc) {
        verifyRun(true);
        int port = Integer.parseInt(read("port.txt"));
        check(port > 1023 && port <= 65535 && port != 25565, "Invalid temporary test port");
        var address = new ServerAddress(LOOPBACK, port);
        var data = new ServerData("AeroLab", LOOPBACK + ":" + port, ServerData.Type.OTHER);
        ConnectScreen.startConnecting(mc.gui.screen(), mc, address, data, false, null);
    }

    static boolean guest(Minecraft mc, int t) {
        try {
            if (!(BASELINE ? BaselineGuest.step(mc, t) : Guest.step(mc, t))) return false;
        } catch (RuntimeException | Error ex) {
            signal("done.txt", "FAIL");
            throw ex;
        }
        signal("done.txt", "PASS");
        return true;
    }

    private static final class BaselineGuest {
        private static int mounted = -1;
        private static double mostNoseUp;

        static boolean step(Minecraft mc, int t) {
            check(t < 480, "Baseline flight timeout, last status=" + AerobaticsClient.status());
            if (t == 0) {
                AerobaticsClient.settings().enabled = false;
                AerobaticsClient.settings().assist = false;
                AerobaticsClient.changed();
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                signal("ready.txt", "AeroGuest");
            }
            var caps = FlyMeApi.currentControlCapabilities().orElse(null);
            var pose = FlyMeApi.currentVehicleAttitude().orElse(null);
            if (caps == null || pose == null || !pose.localPlayerPiloting()) return false;
            if ("HELICOPTER".equals(caps.flightProfile())) {
                if (!AerobaticsClient.flying()) return false;
                check(caps.independentAxes() && caps.pitchLimit() == 48f && !caps.continuousRoll(),
                        "Unexpected helicopter capabilities on the .2 server");
                System.out.println("[LAB] .2 helicopter keeps ordinary three axes and the 48-degree limits");
                return true;
            }
            check("AIRPLANE".equals(caps.flightProfile()) && caps.independentAxes() && caps.pitchLimit() >= 180,
                    "Fixed wing lost body axes on the .2 server");
            if (mounted < 0) mounted = t;
            int elapsed = t - mounted;
            if (elapsed == 5) {
                mc.player.setXRot(42);
                mc.player.xRotO = 42;
            }
            if (elapsed == 9) {
                check(mc.gameRenderer.mainCamera().forwardVector().y() < -.55f, "Camera must start angled down");
                AerobaticsClient.settings().enabled = true;
                AerobaticsClient.changed();
            }
            var keys = AerobaticsClient.bindings();
            keys[4].setDown(elapsed >= 16 && elapsed < 100);
            keys[1].setDown(elapsed >= 100 && elapsed < 168);
            if (elapsed == 25) {
                check(AerobaticsClient.fixedPitchCamera() && Math.abs(mc.gameRenderer.mainCamera().xRot()) < .2
                        && Math.abs(mc.player.getXRot() - 42) < .2, "Baseline client camera did not zero");
                System.out.println("[LAB] .2 server, fixed-wing camera zeros from a 42-degree head angle");
            }
            mostNoseUp = Math.min(mostNoseUp, pose.pitch());
            if (elapsed == 180) {
                check(mostNoseUp < -100 && !pose.onGround(), "Baseline fixed-wing pitch stopped at vertical");
                System.out.println("[LAB] .2 server, fixed-wing airframe beyond vertical: " + mostNoseUp);
                float directionY = mc.gameRenderer.mainCamera().forwardVector().y();
                check(Math.abs(directionY + Math.sin(Math.toRadians(pose.pitch()))) < .05,
                        "Fixed-wing camera did not follow past vertical");
                Probe.shot(mc);
                signal("helicopter.txt", "ready");
            }
            return false;
        }
    }

    private static final class Guest {
        private static KeyMapping throttle, steer;
        private static VehicleAttitude origin;
        private static int mounted;
        private static double maxTravel, maxTurn;

        static boolean step(Minecraft mc, int t) {
            if (t == 0) {
                throttle = KeyMapping.get("key.flymetothemcoo.throttle_up");
                steer = KeyMapping.get("key.flymetothemcoo.steer_right");
                check(throttle != null && steer != null, "Missing native Fly mappings");
                AerobaticsClient.settings().enabled = true;
                AerobaticsClient.changed();
                signal("ready.txt", "AeroGuest");
            }
            var caps = FlyMeApi.currentControlCapabilities().orElse(null);
            VehicleAttitude a = FlyMeApi.currentVehicleAttitude().orElse(null);
            String status = AerobaticsClient.status();
            check(t < 320, "Legacy flight timeout, last status=" + status);
            if (caps == null || a == null || !a.localPlayerPiloting()) {
                if (t % 20 == 0) System.out.println("[LAB] legacy waiting " + t + " " + status);
                return false;
            }
            check(a.definitionId().equals("aerobatics:airplane") && a.instanceId().equals(caps.instanceId())
                    && !caps.independentAxes(), "Unexpected legacy capabilities " + caps);
            check(status.equals(Component.translatable("mcoo_like_jagger.state.channel").getString())
                    && !AerobaticsClient.capture(0), "Unexpected control ownership " + status);
            if (origin == null) {
                origin = a;
                mounted = t;
                System.out.println("[LAB] legacy " + caps + " status=" + status);
            }
            int elapsed = t - mounted;
            // Drive only Fly's original bindings. The add-on's own axes stay at zero.
            throttle.setDown(elapsed < 72);
            steer.setDown(elapsed >= 40 && elapsed < 65);
            maxTravel = Math.max(maxTravel, Math.hypot(a.x() - origin.x(), a.z() - origin.z()));
            maxTurn = Math.max(maxTurn, Math.abs(Math.IEEEremainder(a.yaw() - origin.yaw(), 360)));
            if (elapsed == 55) Probe.shot(mc);
            if (elapsed < 85) return false;
            System.out.printf(Locale.ROOT, "[LAB] legacy native travel=%.3f blocks, yaw change=%.3f deg%n",
                    maxTravel, maxTurn);
            check(maxTravel > .5 && maxTurn > 1, "Native controls did not move and turn the plane");
            return true;
        }
    }
}
