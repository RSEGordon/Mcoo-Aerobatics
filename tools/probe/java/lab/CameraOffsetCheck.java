package lab;

import dev.mcoo.aerobatics.AerobaticsClient;
import dev.mcoo.aerobatics.integration.FlightProvider;
import dev.flymetothemcoo.api.VehicleAttitude;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class CameraOffsetCheck {
    private static Vec3 rear, front, first, offsetRear;
    private static double uprightVertical;
    private static boolean inverted;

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

    private static void verifyCentered(Minecraft client, String view) {
        var vehicle = client.player.getVehicle();
        var center = vehicle.getBoundingBox().getCenter();
        var left = new Vec3(client.gameRenderer.mainCamera().leftVector());
        double seatOffset = client.player.position().subtract(center).dot(left);
        double cameraOffset = position(client).subtract(center).dot(left);
        require(Math.abs(seatOffset) > 1 && Math.abs(cameraOffset) < .08,
                view + " centers on the vehicle with lateral seat displacement " + seatOffset
                        + " and camera displacement " + cameraOffset);
    }

    private static Vec3 renderedCenter(Minecraft client, VehicleAttitude pose) {
        var vehicle = client.player.getVehicle();
        var offset = vehicle.getBoundingBox().getCenter().subtract(vehicle.position());
        var axes = new Quaternionf().rotationYXZ((float) Math.toRadians(-pose.yaw()),
                (float) Math.toRadians(pose.pitch()), (float) Math.toRadians(pose.roll()));
        var center = axes.transform(new Vector3f((float) offset.x, (float) offset.y, (float) offset.z));
        return new Vec3(pose.x() + center.x, pose.y() + center.y, pose.z() + center.z);
    }

    static boolean rollStep(Minecraft client, int tick) {
        if (tick == 0) {
            AerobaticsClient.settings().setEnabledFor("SPACESHIP", true);
            offsets(0, .5, 0);
            client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            client.player.connection.sendCommand("flymetothemcoo proxy def aerobatics:droplet");
        }
        var keys = AerobaticsClient.bindings();
        keys[4].setDown(tick >= 65 && tick < 155);
        keys[3].setDown(tick >= 180 && tick < 248 && !inverted);
        if (tick >= 175 && tick <= 275) {
            var pose = AerobaticsClient.cameraAttitude();
            var camera = client.gameRenderer.mainCamera();
            var center = renderedCenter(client, pose);
            var delta = camera.position().subtract(center);
            double vehicleUpOnScreen = -delta.dot(new Vec3(camera.upVector()));
            if (tick == 175) {
                uprightVertical = vehicleUpOnScreen;
                require(Math.abs(uprightVertical + 1.1) < .08 && delta.y > 1, "upright rear camera offset");
            }
            if (!inverted && Math.abs(pose.roll()) > 176) {
                require(delta.y < -1 && Math.abs(vehicleUpOnScreen - uprightVertical) < .08,
                        "inverted camera orbits the vehicle and retains framing, world Y offset " + delta.y
                                + ", vehicle height in view " + vehicleUpOnScreen);
                inverted = true;
            }
            if (tick == 262) client.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            if (tick == 275) {
                require(camera.upVector().y() < -.9f && delta.y < -1
                                && Math.abs(vehicleUpOnScreen - uprightVertical) < .08,
                        "inverted front camera retains framing, world Y offset " + delta.y
                                + ", vehicle height in view " + vehicleUpOnScreen);
                offsets(0, 0, 0);
            }
        }
        if (tick < 284) return false;
        require(inverted, "passed the inverted point in the rolling view");
        var camera = client.gameRenderer.mainCamera();
        double defaultHeight = position(client).subtract(renderedCenter(client, AerobaticsClient.cameraAttitude()))
                .dot(new Vec3(camera.upVector()));
        require(Math.abs(defaultHeight - .6) < .08, "pack's default height also follows the vehicle roll");
        return true;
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
                verifyCentered(client, "rear");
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
                verifyCentered(client, "front");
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
