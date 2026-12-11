package net.tay.bodcontroller;

import dev.isxander.controlify.api.ControlifyApi;
import dev.isxander.controlify.api.bind.ControlifyBindApi;
import dev.isxander.controlify.api.bind.InputBinding;
import dev.isxander.controlify.api.bind.InputBindingSupplier;
import dev.isxander.controlify.bindings.BindContext;
import dev.isxander.controlify.bindings.input.Input;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.isxander.controlify.controller.input.GamepadInputs;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Controller buttons for the dragon actions FAUNA and Book of Dragons only expose as key bindings.
 *
 * They are registered as real Controlify bindings, so they appear in Controlify's controller
 * settings and can be rebound there. Defaults come from {@link BodConfig} and avoid every input
 * Controlify already uses in game (see
 * {@code assets/controlify/controllers/default_bind/default.json}): B/east is unused while playing,
 * and the MISC buttons are the extra paddles handhelds like the ROG Ally expose.
 *
 * This class references Controlify types, so it is only loaded once Controlify has called the
 * entrypoint - see {@link ActionBridge} for the Controlify-free indirection.
 */
final class ControlifyActions implements ActionBridge.Actions {
    private static final String NAMESPACE = "bod_controller_companion";

    private static boolean registered;

    private InputBindingSupplier grab;
    private InputBindingSupplier secondaryAbility;
    private InputBindingSupplier freeCamera;
    private InputBindingSupplier targetLock;
    private InputBindingSupplier dragonInventory;

    private ControlifyActions() {
    }

    /** Called from {@link ControlifyEntrypointImpl} before Controlify locks its bind registry. */
    static synchronized void register(ControlifyBindApi api) {
        if (registered) {
            return;
        }
        registered = true;
        BodConfig config = BodConfig.get();
        ControlifyActions actions = new ControlifyActions();
        actions.grab = register(api, "dragon_grab", config.bindGrab);
        actions.secondaryAbility = register(api, "dragon_secondary_ability", config.bindSecondaryAbility);
        actions.freeCamera = register(api, "dragon_free_camera", config.bindFreeCamera);
        actions.targetLock = register(api, "dragon_target_lock", config.bindTargetLock);
        actions.dragonInventory = register(api, "dragon_inventory", config.bindDragonInventory);
        ActionBridge.install(actions);
    }

    private static InputBindingSupplier register(ControlifyBindApi api, String id, String defaultInput) {
        String key = NAMESPACE + ".bind." + id;
        Component category = Component.translatable(NAMESPACE + ".category");
        return api.registerBinding(builder -> {
            builder.id(NAMESPACE, id)
                    .name(Component.translatable(key))
                    .description(Component.translatable(key + ".desc"))
                    .category(category)
                    .allowedContexts(BindContext.IN_GAME);
            Input input = safeInput(defaultInput);
            if (input != null) {
                builder.defaultInput(input);
            }
            return builder;
        });
    }

    /** A bad id in the config must cost one default, not the whole registration. */
    private static Input safeInput(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        if (location == null) {
            return null;
        }
        try {
            return GamepadInputs.getBind(location);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public boolean grab() {
        return held(grab);
    }

    @Override
    public boolean secondaryAbility() {
        return held(secondaryAbility);
    }

    @Override
    public boolean freeCamera() {
        return held(freeCamera);
    }

    @Override
    public boolean targetLock() {
        return held(targetLock);
    }

    @Override
    public boolean dragonInventory() {
        return held(dragonInventory);
    }

    /** Current button state; edges are the caller's business so a fast tap is not lost. */
    private static boolean held(InputBindingSupplier supplier) {
        if (supplier == null) {
            return false;
        }
        try {
            ControllerEntity controller = ControlifyApi.get().getCurrentController().orElse(null);
            if (controller == null) {
                return false;
            }
            InputBinding binding = supplier.onOrNull(controller);
            return binding != null && binding.digitalNow();
        } catch (Throwable t) {
            return false;
        }
    }
}
