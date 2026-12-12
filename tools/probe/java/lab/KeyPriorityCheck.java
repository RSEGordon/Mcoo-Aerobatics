package lab;

import com.mojang.blaze3d.platform.InputConstants;
import dev.mcoo.aerobatics.AerobaticsClient;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

final class KeyPriorityCheck {
    private static int ready = -1;

    private static void check(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
        System.out.println("[LAB] " + detail);
    }

    static boolean step(Minecraft client, int tick) {
        var settings = AerobaticsClient.settings();
        if (tick == 0) {
            settings.enabled = true;
            settings.assist = false;
            AerobaticsClient.changed();
            client.player.connection.sendCommand("flymetothemcoo proxy def aerobatics:airplane");
        }
        if (ready < 0) {
            if (tick > 140) throw new AssertionError("Flight never took control");
            if (!AerobaticsClient.flying()) return false;
            ready = tick;
        }
        var keys = AerobaticsClient.bindings();
        var options = client.options;
        var drop = KeyMappingHelper.getBoundKeyOf(options.keyDrop);
        var attack = KeyMappingHelper.getBoundKeyOf(options.keyAttack);
        var inventory = KeyMappingHelper.getBoundKeyOf(options.keyInventory);
        var perspective = KeyMappingHelper.getBoundKeyOf(options.keyTogglePerspective);
        if (tick == ready) {
            keys[3].setKey(drop);
            keys[2].setKey(attack);
            KeyMapping.resetMapping();
            checkRoute(drop, keys[3], options.keyDrop);
            checkRoute(attack, keys[2], options.keyAttack);
            checkUnclaimed(inventory, options.keyInventory);
            checkUnclaimed(perspective, options.keyTogglePerspective);
            System.out.println("[LAB] inventory and F5 work on their ordinary bindings");
        }
        if (tick == ready + 1) {
            Probe.focus = false;
            KeyMapping.set(drop, true);
            KeyMapping.click(drop);
            check(options.keyDrop.isDown() && options.keyDrop.consumeClick(),
                    "normal bindings recover on focus loss");
            KeyMapping.set(drop, false);
            keys[3].consumeClick();
        }
        if (tick == ready + 3) {
            Probe.focus = true;
            client.mouseHandler.grabMouse();
        }
        if (tick == ready + 10) {
            check(AerobaticsClient.flying(), "flight recaptures after focus returns");
            settings.enabled = false;
            AerobaticsClient.changed();
            KeyMapping.click(drop);
            check(options.keyDrop.consumeClick(), "Q drops normally after stopping Aerobatics");
            keys[3].consumeClick();
            return true;
        }
        return false;
    }

    static void checkRoute(InputConstants.Key key, KeyMapping flight, KeyMapping normal) {
        KeyMapping.set(key, true);
        KeyMapping.click(key);
        check(flight.isDown() && flight.consumeClick() && !normal.isDown() && !normal.consumeClick(),
                "flight wins shared binding with " + normal.getName());
        KeyMapping.set(key, false);
        if (flight.isDown() || normal.isDown()) throw new AssertionError("Shared key remained down after release");
    }

    private static void checkUnclaimed(InputConstants.Key key, KeyMapping normal) {
        KeyMapping.click(key);
        if (!normal.consumeClick()) throw new AssertionError("Unshared key blocked: " + normal.getName());
    }
}
