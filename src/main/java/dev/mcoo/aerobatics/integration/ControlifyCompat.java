package dev.mcoo.aerobatics.integration;

import dev.isxander.controlify.api.ControlifyApi;
import dev.isxander.controlify.api.ControlifyEntrypoint;
import dev.isxander.controlify.api.action.ActionAccessor;
import dev.isxander.controlify.api.action.ActionEvents;
import dev.isxander.controlify.api.action.ActionLayerMode;
import dev.isxander.controlify.api.action.ActionSpec;
import dev.isxander.controlify.api.action.BuiltinActionLayers;
import dev.isxander.controlify.api.controller.Controller;
import dev.isxander.controlify.api.ingame.look.LookEvents;
import dev.isxander.controlify.api.screenop.ScreenBehaviour;
import dev.isxander.controlify.api.screenop.ScreenopEvents;
import dev.isxander.controlify.api.screenop.VirtualMouseMode;
import dev.mcoo.aerobatics.AerobaticsClient;
import dev.mcoo.aerobatics.input.PadInput;
import dev.mcoo.aerobatics.ui.AerobaticsScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Loaded by Controlify only. No optional class appears in the core entrypoint's type graph. */
public final class ControlifyCompat implements ControlifyEntrypoint {
    private static final Identifier FLIGHT = id("flight");
    private static final Identifier HELI = id("heli");
    private static final Identifier ROAD = id("road");
    private static final Identifier HEADING = id("heading");
    private static final Identifier SHIP_TRAVEL = id("ship_travel");
    private static final Identifier SHIP_NORMAL = id("ship_normal");
    private static final Identifier SHIP_ACRO = id("ship_acro");
    private static final Identifier SHIP_LOOK = id("ship_look");
    private static final String[] NAMES = {"down", "up", "left", "right", "increase", "decrease",
            "yaw_left", "yaw_right", "strafe_left", "strafe_right",
            "ship_climb", "ship_descend", "ship_forward", "ship_backward",
            "ship_steer_left", "ship_steer_right", "ship_strafe_left", "ship_strafe_right",
            "ship_roll_left", "ship_roll_right", "ship_yaw_left", "ship_yaw_right",
            "ship_pitch_down", "ship_pitch_up", "road_drive", "road_reverse", "road_steer_left", "road_steer_right", "road_handbrake",
            "road_look_left", "road_look_right", "road_look_up", "road_look_down", "road_rear",
            "star_thrust", "star_brake", "star_rise", "star_sink", "star_boost",
            "star_view_left", "star_view_right", "star_view_up", "star_view_down", "star_slide_mode",
            "heli_raise","heli_lower","heli_left","heli_right","heli_hover","heli_fine","heli_level",
            "heli_forward","heli_back","heli_bank_l","heli_bank_r","heli_view_l","heli_view_r","heli_view_u","heli_view_d",
            "road_shift_up", "road_shift_down"};
    private static final Identifier[] LAYERS = {FLIGHT, FLIGHT, FLIGHT, FLIGHT, FLIGHT, FLIGHT,
            HEADING, HEADING, FLIGHT, FLIGHT, SHIP_NORMAL, SHIP_NORMAL, SHIP_NORMAL, SHIP_NORMAL,
            SHIP_NORMAL, SHIP_NORMAL, SHIP_ACRO, SHIP_ACRO, SHIP_ACRO, SHIP_ACRO,
            SHIP_ACRO, SHIP_ACRO, SHIP_ACRO, SHIP_ACRO, ROAD, ROAD, ROAD, ROAD, ROAD, ROAD, ROAD, ROAD, ROAD, ROAD,
            SHIP_ACRO, SHIP_ACRO, SHIP_ACRO, SHIP_ACRO, SHIP_ACRO, SHIP_LOOK, SHIP_LOOK, SHIP_LOOK, SHIP_LOOK, SHIP_LOOK,
            HELI,HELI,HELI,HELI,HELI,HELI,HELI,HELI,HELI,HELI,HELI,HELI,HELI,HELI,HELI,ROAD,ROAD};
    private final ActionAccessor[] actions = new ActionAccessor[NAMES.length];

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(AerobaticsClient.MOD_ID, path);
    }

    @Override public void onControlifyInitialize() {
        ActionEvents.REGISTER_LAYERS.subscribeForever(registry -> {
            registry.layer(ROAD).mode(ActionLayerMode.OVERLAY).requires(BuiltinActionLayers.IN_GAME)
                    .above(BuiltinActionLayers.IN_GAME).below(BuiltinActionLayers.RADIAL_MENU)
                    .activeWhen(mc -> AerobaticsClient.driving()).register();
            registry.layer(FLIGHT).mode(ActionLayerMode.OVERLAY).requires(BuiltinActionLayers.IN_GAME)
                    .above(BuiltinActionLayers.IN_GAME).below(BuiltinActionLayers.RADIAL_MENU)
                    .activeWhen(mc -> AerobaticsClient.flying() && !AerobaticsClient.spaceshipPiloting() && !AerobaticsClient.helicopter()).register();
            registry.layer(HELI).mode(ActionLayerMode.OVERLAY).requires(BuiltinActionLayers.IN_GAME)
                    .above(BuiltinActionLayers.IN_GAME).below(BuiltinActionLayers.RADIAL_MENU)
                    .activeWhen(mc -> AerobaticsClient.flying() && AerobaticsClient.helicopter()).register();
            // Free Look returns just the right stick to Controlify. Throttles stay bound.
            registry.layer(HEADING).mode(ActionLayerMode.OVERLAY).requires(FLIGHT).above(FLIGHT)
                    .below(BuiltinActionLayers.RADIAL_MENU)
                    .activeWhen(mc -> !FlightProvider.freeLook()).register();
            registry.layer(SHIP_TRAVEL).mode(ActionLayerMode.OVERLAY).requires(BuiltinActionLayers.IN_GAME)
                    .above(BuiltinActionLayers.IN_GAME).below(BuiltinActionLayers.RADIAL_MENU)
                    .activeWhen(mc -> AerobaticsClient.spaceshipPiloting()).register();
            registry.layer(SHIP_NORMAL).mode(ActionLayerMode.OVERLAY).requires(SHIP_TRAVEL).above(SHIP_TRAVEL)
                    .below(BuiltinActionLayers.RADIAL_MENU)
                    .activeWhen(mc -> !AerobaticsClient.flying()).register();
            registry.layer(SHIP_ACRO).mode(ActionLayerMode.OVERLAY).requires(SHIP_TRAVEL).above(SHIP_TRAVEL)
                    .below(BuiltinActionLayers.RADIAL_MENU)
                    .activeWhen(mc -> AerobaticsClient.flying()).register();
            registry.layer(SHIP_LOOK).mode(ActionLayerMode.OVERLAY).requires(SHIP_ACRO).above(SHIP_ACRO)
                    .below(BuiltinActionLayers.RADIAL_MENU)
                    .activeWhen(mc -> !FlightProvider.freeLook()).register();
        });
        ActionEvents.REGISTER_ACTIONS.subscribeForever(registry -> {
            for (int i = 0; i < actions.length; i++) {
                actions[i] = registry.register(ActionSpec.builder().id(id(NAMES[i]))
                        .category(Component.translatable("key.category.mcoo_like_jagger.controls"))
                        .name(Component.translatable("key.mcoo_like_jagger." + NAMES[i]))
                        .layer(LAYERS[i]).build());
            }
            PadInput.attach(() -> read(ControlifyApi.get()));
            FlightProvider.viewSource = () -> view;
            FlightProvider.heliSource = () -> readHeli(ControlifyApi.get());
            if (AerobaticsClient.groundAvailable()) GroundProvider.attach(() -> readRoad(ControlifyApi.get()));
        });
        ActionEvents.REGISTER_PROXIES.subscribeForever(manager -> {
            var mappings = AerobaticsClient.bindings();
            for (var key : AerobaticsClient.shipBindings()) manager.dontAutoProxyKeyMapping(key);
            for (var key : AerobaticsClient.heliBindings()) manager.dontAutoProxyKeyMapping(key);
            for (var key : AerobaticsClient.groundBindings()) manager.dontAutoProxyKeyMapping(key);
            for (int i = 0; i < 6; i++) manager.dontAutoProxyKeyMapping(mappings[i]);
            manager.dontAutoProxyKeyMapping(mappings[AerobaticsClient.STRAFE_LEFT]);
            manager.dontAutoProxyKeyMapping(mappings[AerobaticsClient.STRAFE_RIGHT]);
            // Toggle and settings remain standard mod key proxies in Controlify.
        });
        LookEvents.REGISTER.subscribeForever(registry -> {
            for (Identifier layer : new Identifier[] {FLIGHT, SHIP_LOOK, HELI}) {
                registry.registerScaler(layer, controller -> (context, scales) -> {
                    if (AerobaticsClient.flying() && !FlightProvider.freeLook()) {
                        scales.rate(0, 0);
                        scales.direct(0, 0);
                    }
                });
            }
        });
        ScreenopEvents.REGISTER_SCREEN_BEHAVIOURS.subscribeForever(registry ->
                registry.register(AerobaticsScreen.class, context -> {
                    context.virtualMouse().setMode(VirtualMouseMode.ENABLED);
                    return new ScreenBehaviour() {};
                }));
    }

    private float axis(Controller controller, int index) {
        var action = actions[index].onOrNull(controller);
        if (action == null) return 0;
        float value = action.continuous().getContinuous();
        return value == 0f && action.latch().isLatchActive() ? 1f : value;
    }

    private FlightProvider.HeliPad readHeli(ControlifyApi api) {
        if (!api.currentInputMode().isController()) return null;
        var c=api.getCurrentController().orElse(null);
        if (c==null) return null;
        return new FlightProvider.HeliPad(axis(c,44)-axis(c,45),axis(c,47)-axis(c,46),axis(c,51)-axis(c,52),
                axis(c,54)-axis(c,53),axis(c,56)-axis(c,55),axis(c,58)-axis(c,57),
                axis(c,48)>.5f,axis(c,49)>.5f,axis(c,50)>.5f);
    }

    private GroundProvider.Pedals readRoad(ControlifyApi api) {
        var c = api.getCurrentController().orElse(null);
        if (c == null || !api.currentInputMode().isController()) return null;
        return new GroundProvider.Pedals(axis(c,24), axis(c,25), axis(c,26), axis(c,27), axis(c,28) > .5f,
                axis(c,30) - axis(c,29), axis(c,32) - axis(c,31), axis(c,33) > .5f,
                axis(c,59) > .5f, axis(c,60) > .5f);
    }

    private FlightProvider.ShipView view = FlightProvider.ShipView.IDLE;
    private boolean awaitCenter;

    private PadInput read(ControlifyApi api) {
        view = FlightProvider.ShipView.IDLE;
        if (!api.currentInputMode().isController()) return null;
        Controller c = api.getCurrentController().orElse(null);
        if (c == null) return null;
        if (AerobaticsClient.spaceshipPiloting()) {
            float climb = axis(c, 10), descend = axis(c, 11);
            float forward = axis(c, 12), backward = axis(c, 13);
            if (!AerobaticsClient.flying()) {
                return new PadInput(0, 0, 0, 0, climb, descend,
                        axis(c, 14), axis(c, 15), 0, 0, forward, backward);
            }
            float x = axis(c,40)-axis(c,39), y = axis(c,42)-axis(c,41);
            boolean slide = axis(c,43) > .5f;
            // Releasing L3 before centering must not swing the camera sideways.
            awaitCenter = slide || awaitCenter && Math.hypot(x,y) > .08;
            double radius = Math.hypot(x,y);
            float scale = slide && radius > .08 ? (float)(.45*Math.pow((Math.min(1,radius)-.08)/.92,1.5)/radius) : 0;
            view = new FlightProvider.ShipView(awaitCenter ? 0 : x,awaitCenter ? 0 : y,axis(c,38)>.5f,x*scale,-y*scale);
            return new PadInput(axis(c,22),axis(c,23),axis(c,18),axis(c,19),axis(c,36),axis(c,37),
                    axis(c,20),axis(c,21),axis(c,16),axis(c,17),axis(c,34),axis(c,35));
        }
        return new PadInput(axis(c,0), axis(c,1), axis(c,2), axis(c,3),
                axis(c,4), axis(c,5), axis(c,6), axis(c,7), axis(c,8), axis(c,9));
    }
}
