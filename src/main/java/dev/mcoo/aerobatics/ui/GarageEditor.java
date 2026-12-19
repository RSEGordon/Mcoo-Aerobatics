package dev.mcoo.aerobatics.ui;

import dev.flymetothemcoo.api.GarageTuning;
import net.minecraft.client.Minecraft;

/** Keep optional API 1.11 types out of the settings screen's class signature. */
public final class GarageEditor {
    private GarageEditor() {}

    public static void register() {
        GarageTuning.register("mcoo_like_jagger.ui.garage_tune", car -> {
            var b=car.specs().bounds();
            var d=car.specs().differential();
            var selection=new AerobaticsScreen.Selection(car.instanceId(),car.name(),
                    new double[]{b.gearMin(),b.driftMin(),b.brakeMin(),b.suspensionMin(),b.steeringMin()},
                    new double[]{b.gearMax(),b.driftMax(),b.brakeMax(),b.suspensionMax(),b.steeringMax()},
                    d==null ? null : new float[]{d.front(),d.accel(),d.coast()});
            Minecraft.getInstance().gui.setScreen(new AerobaticsScreen(selection));
        });
    }
}
