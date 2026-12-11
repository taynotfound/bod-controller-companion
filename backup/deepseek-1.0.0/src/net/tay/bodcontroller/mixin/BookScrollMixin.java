package net.tay.bodcontroller.mixin;

import net.minecraft.client.gui.screens.Screen;
import net.tay.bodcontroller.ScrollSmoother;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every scroll event that reaches the book is treated by its spreads as one mouse-wheel notch.
 * Controlify's virtual mouse instead fires a fractional event per frame, which is how a held right
 * stick scrolled the relations list from top to bottom in about a second. Funnel the scroll
 * through {@link ScrollSmoother} so the controller behaves like a wheel: whole notches, a sane
 * rate, and nothing at all while the stick rests.
 */
@Mixin(targets = "net.magister.bookofdragons.client.gui.book.BookOfDragonsScreen", remap = false)
public abstract class BookScrollMixin {
    @Unique
    private ScrollSmoother bod$smoother;

    @Unique
    private boolean bod$filtering;

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void bod$smoothScroll(double mouseX, double mouseY, double scrollX, double scrollY,
                                  CallbackInfoReturnable<Boolean> cir) {
        // Re-entered from our own filtered call below: let the real method run.
        if (bod$filtering || scrollY == 0.0D) {
            return;
        }
        try {
            double filtered = bod$smoother().accept(scrollY);
            if (filtered == scrollY) {
                return; // untouched (physical wheel)
            }
            if (filtered == 0.0D) {
                cir.setReturnValue(false);
                return;
            }
            Screen self = (Screen) (Object) this;
            bod$filtering = true;
            try {
                cir.setReturnValue(self.mouseScrolled(mouseX, mouseY, scrollX, filtered));
            } finally {
                bod$filtering = false;
            }
        } catch (Throwable ignored) {
            // Fall through to the unfiltered call rather than eating the scroll.
        }
    }

    @Unique
    private ScrollSmoother bod$smoother() {
        if (bod$smoother == null) {
            bod$smoother = new ScrollSmoother();
        }
        return bod$smoother;
    }
}
