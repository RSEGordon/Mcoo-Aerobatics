package lab;

import dev.flymetothemcoo.api.FlyMeApi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;

final class NozzleCheck {
    static boolean step(Minecraft mc, int t, boolean reheat) throws Exception {
        if (t == 0) {
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            mc.player.connection.sendCommand("flymetothemcoo proxy def " +
                    (reheat ? "concorde_sst:concorde" : "ca_eclipse:eclipse_silver"));
        }
        if (t == 70 || t == 305) {
            var s = ((java.util.Optional<?>) FlyMeApi.class.getMethod("currentEngineStatus").invoke(null)).orElseThrow();
            var ports = (java.util.List<?>) s.getClass().getMethod("nozzles").invoke(s);
            boolean active = (boolean) s.getClass().getMethod("afterburnerActive").invoke(s);
            System.out.println("[LAB] ports=" + ports.size() + " active=" + active + " " + s.toString().substring(0, 145));
            boolean legacy = "legacy_jet".equals(System.getProperty("lab.profile"));
            if (ports.size() != (reheat ? 4 : legacy ? 0 : 2) || active != (reheat && t == 305)) throw new AssertionError(s);
            if (t == 305 && !(boolean)s.getClass().getMethod("boostActive").invoke(s)) throw new AssertionError("no boost");
            for (var p : ports) if ((boolean)p.getClass().getMethod("supportsAfterburner").invoke(p) != reheat) throw new AssertionError(p);
            Probe.shot(mc);
        }
        if (t == 80) {
            var toggle = Class.forName("dev.flymetothemcoo.core.VehicleToggle");
            Class.forName("dev.flymetothemcoo.adapter262.client.net.ClientGuiState")
                    .getMethod("setToggle", String.class, toggle, boolean.class)
                    .invoke(null, FlyMeApi.currentVehicleAttitude().orElseThrow().instanceId(), toggle.getField("AFTERBURNER").get(null), true);
            KeyMapping.get("key.flymetothemcoo.throttle_up").setDown(true);
        }
        return t > 315;
    }
}
