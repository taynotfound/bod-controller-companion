package net.tay.bodcontroller;

import me.shedaniel.clothconfig2.api.AbstractConfigListEntry;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * In-game settings screen, reachable from the mod list. Built with Cloth Config, so this class is
 * only loaded when Cloth Config is installed - see ClientBootstrap for the guard.
 *
 * Entries write into the live {@link BodConfig} instance when the screen is saved, so scrolling and
 * flight changes take effect immediately; the button ids are only read at startup. Two extra
 * buttons are added after Cloth has built its layout: "Reset to defaults", and a controller input
 * test that lists the ids the bind fields expect.
 */
public final class BodConfigScreen {
    private static final String KEY = "bod_controller_companion.config.";

    private BodConfigScreen() {
    }

    public static Screen create(Screen parent) {
        BodConfig config = BodConfig.get();
        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.translatable(KEY + "title"))
                .setSavingRunnable(BodConfig::save);
        ConfigEntryBuilder entries = builder.entryBuilder();

        ConfigCategory scroll = builder.getOrCreateCategory(Component.translatable(KEY + "scroll"));
        scroll.addEntry(entries.startBooleanToggle(Component.translatable(KEY + "smooth_scroll"), config.smoothScroll)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(KEY + "smooth_scroll.tooltip"))
                .setSaveConsumer(value -> config.smoothScroll = value)
                .build());
        scroll.addEntry(entries.startIntSlider(Component.translatable(KEY + "notch_interval"), config.notchIntervalMs, 40, 400)
                .setDefaultValue(90)
                .setTextGetter(value -> Component.translatable(KEY + "notch_interval.value", value))
                .setTooltip(Component.translatable(KEY + "notch_interval.tooltip"))
                .setSaveConsumer(value -> config.notchIntervalMs = value)
                .build());
        scroll.addEntry(entries.startIntSlider(Component.translatable(KEY + "dead_zone"), config.deadZonePerSecondTenths, 0, 100)
                .setDefaultValue(20)
                .setTextGetter(value -> Component.translatable(KEY + "dead_zone.value", value / 10.0F))
                .setTooltip(Component.translatable(KEY + "dead_zone.tooltip"))
                .setSaveConsumer(value -> config.deadZonePerSecondTenths = value)
                .build());

        ConfigCategory flight = builder.getOrCreateCategory(Component.translatable(KEY + "flight"));
        flight.addEntry(entries.startBooleanToggle(Component.translatable(KEY + "flight_enabled"), config.controllerFlightLook)
                .setDefaultValue(true)
                .setTooltip(Component.translatable(KEY + "flight_enabled.tooltip"))
                .setSaveConsumer(value -> config.controllerFlightLook = value)
                .build());
        flight.addEntry(entries.startIntSlider(Component.translatable(KEY + "flight_strength"), config.flightStrengthPercent, 25, 300)
                .setDefaultValue(100)
                .setTextGetter(value -> Component.translatable(KEY + "flight_strength.value", value))
                .setTooltip(Component.translatable(KEY + "flight_strength.tooltip"))
                .setSaveConsumer(value -> config.flightStrengthPercent = value)
                .build());
        flight.addEntry(entries.startIntSlider(Component.translatable(KEY + "flight_max_step"), config.flightMaxStepDegrees, 5, 45)
                .setDefaultValue(15)
                .setTextGetter(value -> Component.translatable(KEY + "flight_max_step.value", value))
                .setTooltip(Component.translatable(KEY + "flight_max_step.tooltip"))
                .setSaveConsumer(value -> config.flightMaxStepDegrees = value)
                .build());

        ConfigCategory buttons = builder.getOrCreateCategory(Component.translatable(KEY + "buttons"));
        buttons.addEntry(entries.startTextDescription(controllerLine()).build());
        buttons.addEntry(entries.startTextDescription(Component.translatable(KEY + "buttons.note")).build());
        buttons.addEntry(entries.startTextDescription(Component.translatable(KEY + "file.note")).build());
        buttons.addEntry(bindField(entries, KEY + "bind.grab", config.bindGrab,
                value -> config.bindGrab = value));
        buttons.addEntry(bindField(entries, KEY + "bind.secondary", config.bindSecondaryAbility,
                value -> config.bindSecondaryAbility = value));
        buttons.addEntry(bindField(entries, KEY + "bind.free_camera", config.bindFreeCamera,
                value -> config.bindFreeCamera = value));
        buttons.addEntry(bindField(entries, KEY + "bind.target_lock", config.bindTargetLock,
                value -> config.bindTargetLock = value));
        buttons.addEntry(bindField(entries, KEY + "bind.dragon_inventory", config.bindDragonInventory,
                value -> config.bindDragonInventory = value));

        builder.setAfterInitConsumer(screen -> decorate(screen, parent));
        return builder.build();
    }

    private static Component controllerLine() {
        String name = ControllerStatus.name();
        return name != null
                ? Component.translatable(KEY + "controller", name)
                : Component.translatable(KEY + "controller.none");
    }

    /**
     * Cloth has no entry type for a button, so the two extra controls are added straight to the
     * finished screen. Every step is guarded: losing these two buttons costs convenience, never the
     * settings themselves. Cloth re-runs this on resize, hence the "already there?" check.
     */
    private static void decorate(Screen screen, Screen parent) {
        try {
            Component reset = Component.translatable(KEY + "reset");
            Component test = Component.translatable(KEY + "test");
            // Cloth puts Save & Exit / Cancel centred on the bottom row, so these sit one row
            // above it - at narrow GUI widths that row reaches into the left corner.
            int y = screen.height - 52;

            if (!hasButton(screen, reset)) {
                addWidget(screen, Button.builder(reset, button -> {
                    BodConfig.resetToDefaults();
                    Minecraft minecraft = Minecraft.getInstance();
                    if (minecraft != null) {
                        minecraft.setScreen(create(parent));
                    }
                }).bounds(10, y, 150, 20).build());
            }

            if (!hasButton(screen, test) && ControllerStatus.available()) {
                addWidget(screen, Button.builder(test, button -> {
                    Minecraft minecraft = Minecraft.getInstance();
                    if (minecraft != null) {
                        minecraft.setScreen(new ControllerTestScreen(screen));
                    }
                }).bounds(168, y, 150, 20).build());
            }
        } catch (Throwable ignored) {
            // No extra buttons on this Cloth version; the entries above still work.
        }
    }

    private static boolean hasButton(Screen screen, Component message) {
        for (GuiEventListener child : screen.children()) {
            if (child instanceof Button button && button.getMessage().equals(message)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static void addWidget(Screen screen, Button button) throws Exception {
        Method method = Screen.class.getDeclaredMethod("addRenderableWidget", GuiEventListener.class);
        method.setAccessible(true);
        method.invoke(screen, button);
    }

    private static AbstractConfigListEntry bindField(ConfigEntryBuilder entries, String key, String value,
                                                     Consumer<String> save) {
        return entries.startStrField(Component.translatable(key), value)
                .setDefaultValue("controlify:button/east")
                .setTooltip(Component.translatable(key + ".tooltip"))
                .setSaveConsumer(save)
                .build();
    }
}
