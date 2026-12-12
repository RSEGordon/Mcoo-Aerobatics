package lab;

import dev.mcoo.aerobatics.AerobaticsClient;
import dev.mcoo.aerobatics.integration.FlightProvider;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

final class CameraOffsetCheck {
    private static Vec3 rear, front, first, offsetRear;

    private static Vec3 position(Minecraft client) {
        return client.gameRenderer.mainCamera().position();
    }

    private static void require(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError(label);
        }
        System.out.println("[LAB] " + label);
    }

    private static void verifyDisplacement(Minecraft client, Vec3 origin, String view) {
        var camera = client.gameRenderer.mainCamera();
        Vec3 delta = position(client).subtract(origin);
        double right = -delta.dot(new Vec3(camera.leftVector()));
        double up = delta.dot(new Vec3(camera.upVector()));
        double back = -delta.dot(new Vec3(camera.forwardVector()));
        require(Math.abs(right - 4) < .08 && Math.abs(up - 2) < .08 && Math.abs(back - 3) < .08,
                view + " displacement (right/up/far) " + right + "/" + up + "/" + back);
    }

    private static void offsets(double right, double up, double distance) {
        var settings = AerobaticsClient.settings();
        settings.cameraRight = right;
        settings.cameraUp = up;
        settings.cameraDistance = distance;
        AerobaticsClient.changed();
    }

    static boolean step(Minecraft client, int tick) {
        var settings = AerobaticsClient.settings();
        switch (tick) {
            case 0 -> {
                require(FlightProvider.supportsCameraOffset(), "host supports offsets");
                settings.enabled = true;
                settings.assist = false;
                offsets(0, 0, 0);
                client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                client.player.connection.sendCommand("flymetothemcoo proxy def aerobatics:helicopter");
            }
            case 42 -> {
                require(AerobaticsClient.flying(), "provider is controlling aircraft");
                rear = position(client);
                offsets(4, 2, 3);
            }
            case 55 -> {
                verifyDisplacement(client, rear, "rear");
                offsetRear = position(client);
                client.player.connection.sendCommand("fill ~-2 ~-1 ~-12 ~-2 ~8 ~12 minecraft:stone");
            }
            case 70 -> {
                double distance = offsetRear.distanceTo(position(client));
                require(distance > 1, "sidewall reduces offset by " + distance);
                client.player.connection.sendCommand("fill ~-2 ~-1 ~-12 ~-2 ~8 ~12 minecraft:air");
            }
            case 86 -> {
                verifyDisplacement(client, rear, "rear after removing wall");
                offsets(0, 0, 0);
                client.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            }
            case 100 -> {
                front = position(client);
                offsets(4, 2, 3);
            }
            case 114 -> {
                verifyDisplacement(client, front, "front");
                client.options.setCameraType(CameraType.FIRST_PERSON);
                offsets(0, 0, 0);
            }
            case 125 -> {
                first = position(client);
                offsets(4, 2, 3);
            }
            case 137 -> {
                require(first.distanceTo(position(client)) < .04, "first person has no positional offset");
                client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                KeyMapping.get("key.flymetothemcoo.free_look").setDown(true);
            }
            case 149 -> {
                require(position(client).distanceTo(offsetRear) > 1, "free look releases the offset");
                KeyMapping.get("key.flymetothemcoo.free_look").setDown(false);
            }
            case 162 -> {
                verifyDisplacement(client, rear, "rear after free look");
                offsets(0, 0, 0);
            }
            case 176 -> {
                require(rear.distanceTo(position(client)) < .04, "zero offset restores baseline");
                return true;
            }
            default -> { }
        }
        return false;
    }
}
