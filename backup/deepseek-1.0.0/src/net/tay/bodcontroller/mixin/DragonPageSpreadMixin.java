package net.tay.bodcontroller.mixin;

import net.magister.bookofdragons.client.gui.book.BookRenderHelper;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.lang.reflect.Field;
import java.util.List;

/**
 * The release button asks for two clicks. Its hover popup ("Click twice to let it go") is drawn
 * over the button and the rest of the page, so with a virtual cursor it both hides the buttons
 * underneath and sits where the second tap lands. Once the button is armed its label already
 * reads "Sure?", so skip drawing that popup for the confirmation window instead.
 *
 * {@code EditableBookSpread.drawPanel} only forwards to {@link BookRenderHelper#drawPanel}, so
 * drawing through the helper directly is pixel-identical to the call being replaced.
 */
@Mixin(targets = "net.magister.bookofdragons.client.gui.book.spread.DragonPageSpread", remap = false)
public abstract class DragonPageSpreadMixin {
    private static final long CONFIRM_MS = 3000L;
    private static final int[] NO_PANEL = new int[4];

    private static Field releaseArmedField;
    private static boolean reflectionFailed;

    @Redirect(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/magister/bookofdragons/client/gui/book/spread/DragonPageSpread;drawPanel(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;Ljava/util/List;IIII)[I"
            ),
            require = 0,
            remap = false
    )
    private int[] bod$skipReleasePopup(GuiGraphics graphics, Font font, List<Component> lines,
                                       int x, int y, int maxWidth, int color) {
        if (bod$isReleaseTip(lines) && bod$isArmed(this)) {
            return NO_PANEL;
        }
        return BookRenderHelper.drawPanel(graphics, font, lines, x, y, maxWidth, color);
    }

    private static boolean bod$isReleaseTip(List<Component> lines) {
        if (lines == null || lines.size() < 2) {
            return false;
        }
        String tip = Component.translatable("book.bookofdragons.dragon.release.tip").getString();
        return tip.equals(lines.get(1).getString());
    }

    private static boolean bod$isArmed(Object self) {
        if (reflectionFailed) {
            return false;
        }
        try {
            if (releaseArmedField == null) {
                Field f = self.getClass().getDeclaredField("releaseArmed");
                f.setAccessible(true);
                releaseArmedField = f;
            }
            long armedAt = releaseArmedField.getLong(self);
            return armedAt != Long.MIN_VALUE && System.currentTimeMillis() - armedAt <= CONFIRM_MS;
        } catch (Throwable t) {
            reflectionFailed = true;
            return false;
        }
    }
}
