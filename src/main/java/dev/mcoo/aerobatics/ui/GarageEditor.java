package dev.mcoo.aerobatics.ui;

import dev.flymetothemcoo.api.GarageTuning;
import dev.mcoo.aerobatics.AerobaticsClient;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;

/** Keep optional API 1.11 types out of the settings screen's class signature. */
public final class GarageEditor {
    private GarageEditor() {}

    public static void register() {
        Consumer<GarageTuning> opener=car -> {
            if (!AerobaticsClient.settings().groundEnabled) return;
            var b=car.specs().bounds();
            var d=car.specs().differential();
            var selection=new AerobaticsScreen.Selection(car.instanceId(),car.name(),
                    new double[]{b.gearMin(),b.driftMin(),b.brakeMin(),b.suspensionMin(),b.steeringMin()},
                    new double[]{b.gearMax(),b.driftMax(),b.brakeMax(),b.suspensionMax(),b.steeringMax()},
                    d==null ? null : new float[]{d.front(),d.accel(),d.coast()});
            Minecraft.getInstance().gui.setScreen(new AerobaticsScreen(selection));
        };
        String key="mcoo_like_jagger.ui.garage_tune";
        try {
            GarageTuning.register(key, opener, () -> AerobaticsClient.settings().groundEnabled
                    ? null : "mcoo_like_jagger.ui.garage_disabled");
        } catch (NoSuchMethodError legacy) {
            // First API 1.11 build lacked a disabled state. Keep the click guard above.
            GarageTuning.register(key, opener);
        }
    }
}
