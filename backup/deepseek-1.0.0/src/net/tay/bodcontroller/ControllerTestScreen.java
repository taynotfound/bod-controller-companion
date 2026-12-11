package net.tay.bodcontroller;

import dev.isxander.controlify.api.ControlifyApi;
import dev.isxander.controlify.controller.ControllerEntity;
import dev.isxander.controlify.controller.input.ControllerStateView;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Live view of everything the controller is reporting, so the input ids that belong in the
 * binding fields can be read off instead of guessed.
 *
 * It only reads Controlify's state ({@link ControllerStateView}) - it never binds, consumes or
 * blocks anything, so opening it cannot change what the controller does.
 */
public final class ControllerTestScreen extends Screen {
    private static final String KEY = "bod_controller_companion.test.";
    private static final int PRESSED = 0x55FF55;
    private static final int RELEASED = 0xAAAAAA;
    private static final int ACTIVE = 0x55FF55;
    private static final int IDLE = 0x777777;

    private final Screen parent;

    public ControllerTestScreen(Screen parent) {
        super(Component.translatable(KEY + "title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(this.width / 2 - 60, this.height - 28, 120, 20)
                .build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Screen.render draws the background itself; calling it again would blur twice.
        super.render(graphics, mouseX, mouseY, partialTick);

        graphics.drawCenteredString(this.font, this.title, this.width / 2, 12, 0xFFFFFF);

        ControllerEntity controller = controller();
        if (controller == null) {
            graphics.drawCenteredString(this.font, Component.translatable(KEY + "none"),
                    this.width / 2, 34, 0xFF5555);
            graphics.drawCenteredString(this.font, Component.translatable(KEY + "none.hint"),
                    this.width / 2, 48, 0x999999);
            return;
        }

        graphics.drawCenteredString(this.font,
                Component.translatable(KEY + "controller", controller.name()), this.width / 2, 30, 0xCCCCCC);
        graphics.drawCenteredString(this.font, Component.translatable(KEY + "hint"),
                this.width / 2, 42, 0x999999);

        ControllerStateView state = state(controller);
        if (state == null) {
            graphics.drawCenteredString(this.font, Component.translatable(KEY + "nostate"),
                    this.width / 2, 70, 0xFF5555);
            return;
        }

        int top = 66;
        int rows = Math.max(4, (this.height - top - 56) / 11);
        int leftX = 14;
        int columnWidth = Math.max(70, (this.width / 2 - 24) / 2);

        graphics.drawString(this.font, Component.translatable(KEY + "buttons"), leftX, top - 13, 0xFFFFFF);
        List<ResourceLocation> buttons = new ArrayList<>(state.getButtons());
        buttons.sort(Comparator.comparing(ResourceLocation::toString));
        for (int i = 0; i < buttons.size(); i++) {
            int column = i / rows;
            if (column > 1) {
                break;
            }
            ResourceLocation id = buttons.get(i);
            boolean down = state.isButtonDown(id);
            int y = top + (i % rows) * 11;
            graphics.drawString(this.font, id.getPath(), leftX + column * columnWidth + 8, y,
                    down ? PRESSED : RELEASED);
            if (down) {
                graphics.fill(leftX + column * columnWidth, y, leftX + column * columnWidth + 4, y + 8, PRESSED);
            }
        }

        int rightX = this.width / 2 + 10;
        graphics.drawString(this.font, Component.translatable(KEY + "axes"), rightX, top - 13, 0xFFFFFF);
        List<ResourceLocation> axes = new ArrayList<>(state.getAxes());
        axes.sort(Comparator.comparing(ResourceLocation::toString));
        for (int i = 0; i < axes.size() && i < rows; i++) {
            ResourceLocation id = axes.get(i);
            float value = state.getAxisState(id);
            boolean active = Math.abs(value) > 0.05F;
            int y = top + i * 11;
            graphics.drawString(this.font, id.getPath(), rightX, y, active ? ACTIVE : RELEASED);
            graphics.drawString(this.font, String.format(Locale.ROOT, "%+.2f", value), rightX + 118, y,
                    active ? ACTIVE : IDLE);

            int bar = rightX + 150;
            int half = 24;
            int clamped = (int) (Math.max(-1.0F, Math.min(1.0F, value)) * half);
            graphics.fill(bar, y + 4, bar + half * 2, y + 5, 0x44FFFFFF);
            if (clamped >= 0) {
                graphics.fill(bar + half, y + 3, bar + half + clamped, y + 6, ACTIVE);
            } else {
                graphics.fill(bar + half + clamped, y + 3, bar + half, y + 6, ACTIVE);
            }
        }

        graphics.drawCenteredString(this.font, Component.translatable(KEY + "footer"),
                this.width / 2, this.height - 44, 0x888888);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }

    private static ControllerEntity controller() {
        try {
            return ControlifyApi.get().getCurrentController().orElse(null);
        } catch (Throwable t) {
            return null;
        }
    }

    private static ControllerStateView state(ControllerEntity controller) {
        try {
            return controller.input().map(input -> input.stateNow()).orElse(null);
        } catch (Throwable t) {
            return null;
        }
    }
}
