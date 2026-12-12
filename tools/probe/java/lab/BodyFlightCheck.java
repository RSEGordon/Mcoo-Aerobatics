package lab;

import dev.flymetothemcoo.api.FlyMeApi;
import dev.flymetothemcoo.api.VehicleAttitude;
import dev.mcoo.aerobatics.AerobaticsClient;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

final class BodyFlightCheck {
    private static double turn, previous, minY, maxY, startZ, maxZ, minUp = 1;
    private static Vec3 bankRight, bankForward;
    private static double originalViewY, totalHeading, previousHeading, lateHeading;
    private static float originalPitch;
    private static VehicleAttitude lateralStart, lateralRight;
    private static double lateralSettledX;
    private static double helicopterRoll, previousRoll, helicopterPitch, helicopterCameraUp = 1;
    private static double recoveryStart, recoveryStep;

    private static VehicleAttitude pose() {
        return FlyMeApi.currentVehicleAttitude().filter(VehicleAttitude::localPlayerPiloting).orElseThrow();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        System.out.println("[LAB] " + message);
    }

    private static void setup(Minecraft client, String vehicle) {
        AerobaticsClient.settings().enabled = true;
        AerobaticsClient.settings().assist = false;
        AerobaticsClient.changed();
        client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        client.player.connection.sendCommand("flymetothemcoo proxy def aerobatics:" + vehicle);
    }

    private static double wrapped(double a) {
        return a - 360 * Math.floor((a + 180) / 360);
    }

    private static Vec3 forward(VehicleAttitude a) {
        double yaw = Math.toRadians(a.yaw()), pitch = Math.toRadians(a.pitch());
        return new Vec3(-Math.sin(yaw)*Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw)*Math.cos(pitch));
    }

    private static Vec3 right(VehicleAttitude a) {
        double y = Math.toRadians(a.yaw()), p = Math.toRadians(a.pitch()), r = Math.toRadians(a.roll());
        return new Vec3(Math.cos(y)*Math.cos(r)-Math.sin(y)*Math.sin(p)*Math.sin(r),
                Math.cos(p)*Math.sin(r), Math.sin(y)*Math.cos(r)+Math.cos(y)*Math.sin(p)*Math.sin(r));
    }

    static boolean airplane(Minecraft client, int t) {
        var keys = AerobaticsClient.bindings();
        if (t == 0) client.player.connection.sendCommand("tp @s 0 90 0 0 0");
        if (t == 10) setup(client, "airplane");
        if (t == 45) check(FlyMeApi.currentControlCapabilities().orElseThrow().pitchLimit() >= 180,
                "both sides negotiated continuous body pitch");
        keys[4].setDown(t >= 23 && t < 155);
        keys[3].setDown(t >= 354 && t < 374);
        keys[1].setDown(t >= 155 && t < 338 || t >= 386 && t < 403);
        if (t >= 155 && t < 350) {
            VehicleAttitude a = pose();
            Vec3 f = forward(a);
            double angle = Math.toDegrees(Math.atan2(-f.y(), f.z()));
            if (t == 155) {
                minY = maxY = a.y();
                startZ = maxZ = a.z();
            } else {
                turn += wrapped(angle - previous);
                maxY = Math.max(maxY, a.y());
                minY = Math.min(minY, a.y());
                maxZ = Math.max(maxZ, a.z());
            }
            previous = angle;
            minUp = Math.min(minUp, client.gameRenderer.mainCamera().upVector().y());
            if (t == 245) Probe.shot(client);
            if (t == 349) {
                check(turn < -350 && turn > -380 && !a.onGround()
                                && maxY - minY > 10 && maxZ - a.z() > 5 && maxZ - startZ > 5,
                        "airborne loop turn=" + turn + " altitudeSpan=" + (maxY-minY)
                                + " forwardExcursion=" + (maxZ-startZ) + " returnTravel=" + (maxZ-a.z()));
                check(minUp < -.8, "third-person camera passes through inverted up=" + minUp);
            }
        }
        if (t == 385) {
            bankRight = right(pose());
            bankForward = forward(pose());
        }
        if (t == 415) {
            Vec3 turnAxis = right(pose());
            Vec3 nose = forward(pose());
            check(bankRight.dot(turnAxis) > .995 && bankForward.dot(nose) < .95
                            && Math.abs(nose.x() - bankForward.x()) > .1,
                    "banked pitch rotates about wing axis dot=" + bankRight.dot(turnAxis));
            return true;
        }
        return false;
    }

    static boolean rotor(Minecraft client, int t) {
        if (t == 0) setup(client, "helicopter");
        if (t == 43) {
            originalViewY = client.gameRenderer.mainCamera().forwardVector().y();
            originalPitch = pose().pitch();
            Probe.mouse(0, 160);
        }
        if (t == 55) {
            double dy = client.gameRenderer.mainCamera().forwardVector().y() - originalViewY;
            check(dy < -.24 && Math.abs(pose().pitch() - originalPitch) < 1,
                    "vertical mouse moves only the rotor camera forwardY delta=" + dy);
            previousHeading = pose().yaw();
        }
        if (t == 57 || t == 63 || t == 68) Probe.mouse(2400, 0);
        if (t > 55 && t <= 175) {
            double yaw = pose().yaw(), step = wrapped(yaw - previousHeading);
            if (step < -.3) throw new AssertionError("unexpected reverse yaw " + step);
            totalHeading += step;
            previousHeading = yaw;
        }
        if (t == 137) lateHeading = totalHeading;
        if (t == 175) {
            check(totalHeading > 20 && totalHeading < 110 && Math.abs(totalHeading-lateHeading) < 1,
                    "fast horizontal input relaxes and stops rightward, total=" + totalHeading
                            + " late drift=" + (totalHeading-lateHeading));
            return true;
        }
        return false;
    }

    static boolean helicopterAxes(Minecraft client, int t) {
        var keys = AerobaticsClient.bindings();
        if (t == 0) client.player.connection.sendCommand("tp @s 0 100 0 0 0");
        if (t == 10) setup(client, "helicopter_nostrafe");
        keys[4].setDown(t >= 22 && t < 130);
        keys[AerobaticsClient.STRAFE_RIGHT].setDown(t >= 145 && t < 182);
        keys[AerobaticsClient.STRAFE_LEFT].setDown(t >= 197 && t < 225);
        keys[1].setDown(t >= 232 && t < 302);
        keys[0].setDown(t >= 318 && t < 388);
        keys[3].setDown(t >= 405 && t < 532);
        if (t == 135) {
            var caps = FlyMeApi.currentControlCapabilities().orElseThrow();
            check(caps.pitchLimit() == 180 && caps.continuousRoll() && !pose().onGround(),
                    "helicopter continuous axes negotiated and airborne");
        }
        if (t == 145) lateralStart = pose();
        if (t == 182) {
            lateralRight = pose();
            check(lateralRight.x() < lateralStart.x() - 6 && Math.abs(lateralRight.z() - lateralStart.z()) < 1
                            && Math.abs(lateralRight.yaw() - lateralStart.yaw()) < .3
                            && Math.abs(lateralRight.roll() - lateralStart.roll()) < .3,
                    "right strafe with zero pack strafe, no bank/yaw, dx=" + (lateralRight.x() - lateralStart.x()));
        }
        if (t == 192) lateralSettledX = pose().x();
        if (t == 196) {
            var a = pose();
            check(Math.abs(a.x() - lateralSettledX) < .12 && Math.abs(a.x() - lateralRight.x()) < 2.5,
                    "right strafe settles after release, coast=" + (a.x() - lateralRight.x()));
        }
        if (t == 229) {
            var a = pose();
            check(a.x() > lateralRight.x() + 4 && Math.abs(a.roll() - lateralStart.roll()) < .3,
                    "left strafe reverses world travel without bank, dx=" + (a.x() - lateralRight.x()));
        }
        if (t >= 232 && t <= 314) helicopterPitch = Math.min(helicopterPitch, pose().pitch());
        if (t == 314) check(helicopterPitch < -100 && !pose().onGround(),
                "helicopter pitch crosses vertical, min=" + helicopterPitch);
        if (t == 404) {
            check(Math.abs(pose().pitch()) < 8, "opposite pitch brings the helicopter upright again");
            previousRoll = pose().roll();
        }
        if (t >= 405 && t <= 543) {
            double roll = pose().roll();
            helicopterRoll += wrapped(roll - previousRoll);
            previousRoll = roll;
            helicopterCameraUp = Math.min(helicopterCameraUp, client.gameRenderer.mainCamera().upVector().y());
        }
        if (t == 468) Probe.shot(client);
        if (t == 543) {
            check(helicopterRoll > 350 && !pose().onGround(), "helicopter completes roll, total=" + helicopterRoll);
            check(helicopterCameraUp < -.95, "third-person camera rolls with helicopter, up=" + helicopterCameraUp);
            return true;
        }
        return false;
    }

    static boolean planeFeel(Minecraft client, int t) {
        var keys = AerobaticsClient.bindings();
        var freeLook = KeyMapping.get("key.flymetothemcoo.free_look");
        if (t == 0) client.player.connection.sendCommand("tp @s 0 115 0 0 0");
        if (t == 10) {
            setup(client, "airplane");
            AerobaticsClient.settings().enabled = false;
            AerobaticsClient.changed();
            client.options.setCameraType(CameraType.FIRST_PERSON);
        }
        if (t == 31) {
            client.player.setXRot(42);
            client.player.xRotO = 42;
        }
        if (t == 35) {
            check(client.gameRenderer.mainCamera().forwardVector().y() < -.55,
                    "fixed-wing initial head pitch deliberately points down");
            AerobaticsClient.settings().enabled = true;
            AerobaticsClient.changed();
        }
        keys[4].setDown(t >= 36 && t < 138);
        keys[1].setDown(t >= 96 && t < 111);
        if (t == 50) {
            check(Math.abs(client.gameRenderer.mainCamera().xRot()) < .2
                    && Math.abs(client.player.getXRot() - 42) < .2,
                    "fixed-wing camera resets to neutral without changing stored head angle");
        }
        if (t == 55) Probe.mouse(0, 280);
        if (t == 59) checkPitch(client, 1, "normal mouse vertical does not add view pitch");
        if (t == 123) {
            check(pose().pitch() < -15 && !pose().onGround(), "aircraft pitched up with S");
            checkPitch(client, 1, "cockpit follows airframe pitch");
            client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }
        if (t == 133) checkPitch(client, 1, "F5 rear follows airframe pitch");
        if (t == 137) {
            freeLook.setDown(true);
            Probe.mouse(120, 280);
        }
        if (t == 144) {
            checkPitch(client, 1, "Alt free look retains only horizontal input");
            freeLook.setDown(false);
            client.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        }
        if (t == 156) checkPitch(client, -1, "F5 front mirrors airframe pitch");
        if (t == 160) {
            recoveryStart = Math.abs(pose().pitch());
            AerobaticsClient.settings().assist = true;
            AerobaticsClient.changed();
        }
        if (t == 165) {
            recoveryStep = recoveryStart - Math.abs(pose().pitch());
            check(recoveryStep >= 0 && recoveryStep < 5, "first five recovery ticks move " + recoveryStep);
        }
        if (t == 251) {
            check(Math.abs(pose().pitch()) < 2, "softer recovery still levels, final pitch=" + pose().pitch());
            return true;
        }
        return false;
    }

    private static void checkPitch(Minecraft client, int mirror, String detail) {
        double view = client.gameRenderer.mainCamera().forwardVector().y();
        check(Math.abs(view - mirror * forward(pose()).y()) < .045, detail + ", camera vertical=" + view);
    }
}
