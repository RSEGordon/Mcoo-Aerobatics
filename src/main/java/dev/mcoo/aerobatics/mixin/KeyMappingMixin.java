package dev.mcoo.aerobatics.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.platform.InputConstants;
import dev.mcoo.aerobatics.AerobaticsClient;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(KeyMapping.class)
abstract class KeyMappingMixin {
    private static final String DISPATCH = "Lnet/minecraft/client/KeyMapping;"
            + "forAllKeyMappings(Lcom/mojang/blaze3d/platform/InputConstants$Key;Ljava/util/function/Consumer;)V";

    @WrapOperation(method = "click", at = @At(value = "INVOKE", target = DISPATCH))
    private static void aerobatics$click(InputConstants.Key key, Consumer<KeyMapping> action, Operation<Void> original) {
        var flight = AerobaticsClient.priorityKeys(key);
        if (flight.isEmpty()) {
            original.call(key, action);
        } else {
            Consumer<KeyMapping> route = mapping -> {
                if (flight.contains(mapping)) action.accept(mapping);
            };
            original.call(key, route);
        }
    }

    @WrapOperation(method = "set", at = @At(value = "INVOKE", target = DISPATCH))
    private static void aerobatics$set(InputConstants.Key key, Consumer<KeyMapping> action, Operation<Void> original,
                                       @Local(argsOnly = true) boolean pressed) {
        var flight = pressed ? AerobaticsClient.priorityKeys(key) : List.<KeyMapping>of();
        if (flight.isEmpty()) {
            original.call(key, action);
        } else {
            Consumer<KeyMapping> route = mapping -> {
                if (flight.contains(mapping)) action.accept(mapping);
                else mapping.setDown(false);
            };
            original.call(key, route);
        }
    }
}
