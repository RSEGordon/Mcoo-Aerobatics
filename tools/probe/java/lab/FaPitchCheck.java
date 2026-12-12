package lab;

import dev.flymetothemcoo.api.FlyMeApi;
import dev.mcoo.aerobatics.AerobaticsClient;
import java.lang.reflect.Method;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

public final class FaPitchCheck {
    public static int ladderPitch, frames;
    private static int lastFrame, frontEntryFrame;
    private static Object projector;
    private static Method getY;
    private static int horizonLevel, horizonUp, horizonDown;

    private static void check(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
        System.out.println("[LAB] " + detail);
    }

    private static int sample(Minecraft client, String label, float min, float max)
            throws ReflectiveOperationException {
        check(AerobaticsClient.flying() && frames > lastFrame, label + " FlightAssistant drew its ladder");
        lastFrame = frames;
        Float pitch = FlyMeApi.currentVehicleAttitude().orElseThrow().pitch();
        Integer horizon = (Integer) getY.invoke(projector, 0f);
        check(ladderPitch >= min && ladderPitch <= max && horizon != null,
                label + " actual ladder pitch=" + ladderPitch + ", horizon row=" + horizon
                        + ", vehicle pitch=" + pitch);
        Probe.shot(client);
        return horizon;
    }

    static boolean step(Minecraft client, int tick) throws ReflectiveOperationException {
        var keys = AerobaticsClient.bindings();
        keys[4].setDown(tick >= 18 && tick < 106);
        keys[1].setDown(tick >= 88 && tick < 100);
        keys[0].setDown(tick >= 181 && tick < 202);
        if (tick == 0) {
            Class<?> type = Class.forName("ru.octol1ttle.flightassistant.api.util.ScreenSpace");
            projector = type.getField("INSTANCE").get(null);
            getY = type.getMethod("getY", float.class);
            client.player.connection.sendCommand("tp @s 0 80 0 0 0");
        }
        if (tick == 10) {
            AerobaticsClient.settings().enabled = true;
            AerobaticsClient.settings().assist = false;
            AerobaticsClient.changed();
            client.options.setCameraType(CameraType.FIRST_PERSON);
            client.player.connection.sendCommand("flymetothemcoo proxy def aerobatics:airplane");
        }
        if (tick == 80) horizonLevel = sample(client, "level/first-person", -4, 4);
        if (tick == 117) horizonUp = sample(client, "nose-up/first-person", 15, 27);
        if (tick == 123) client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        if (tick == 141) sample(client, "nose-up/rear", 15, 27);
        if (tick == 142 && AerobaticsClient.fixedPitchCamera()) {
            KeyMapping.get("key.flymetothemcoo.free_look").setDown(true);
            Probe.mouse(60, 200);
        }
        if (tick == 146 && AerobaticsClient.fixedPitchCamera()) {
            check(frames > lastFrame && ladderPitch >= 15 && ladderPitch <= 27,
                    "horizontal free look retains the airframe pitch ladder");
            KeyMapping.get("key.flymetothemcoo.free_look").setDown(false);
        }
        if (tick == 147) {
            frontEntryFrame = frames;
            client.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        }
        if (tick == 164) {
            Integer front = (Integer) getY.invoke(projector, 0f);
            check(frames == frontEntryFrame && front != null && front < horizonLevel - 35,
                    "front view projects mirrored horizon row=" + front + "; FA hides its front-view ladder");
        }
        if (tick == 172) client.options.setCameraType(CameraType.FIRST_PERSON);
        if (tick == 218) {
            horizonDown = sample(client, "nose-down/first-person", -25, -12);
            check(horizonUp > horizonLevel + 35 && horizonDown < horizonLevel - 35,
                    "FA projected horizon moves down on climb and up on dive");
            return true;
        }
        return false;
    }
}
