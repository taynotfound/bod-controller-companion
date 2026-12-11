package net.tay.bodcontroller;

import dev.isxander.controlify.screenop.ScreenProcessor;
import dev.isxander.controlify.screenop.ScreenProcessorProvider;
import dev.isxander.controlify.virtualmouse.VirtualMouseBehaviour;
import net.magister.bookofdragons.client.gui.CommandWheelScreen;
import net.magister.bookofdragons.client.gui.book.BookOfDragonsScreen;
import net.minecraft.client.gui.screens.Screen;

/**
 * Controlify integration. These custom screens have no vanilla widgets, so Controlify does not
 * enable its virtual mouse for them by default: the cursor never appears, the right stick never
 * scrolls, and nothing can be clicked. Registering a processor whose behaviour is ENABLED gives
 * the book the normal cursor + scroll + click support.
 *
 * This class is only loaded when Controlify is installed; it is called from ClientSetup.
 */
public final class ControlifyCompat {
    private ControlifyCompat() {
    }

    public static void register() {
        ScreenProcessorProvider.registerProvider(BookOfDragonsScreen.class, VmouseProcessor::new);
        // The command wheel picks its card from the mouse position (computeHoverIndex), so it
        // really does need the cursor; it is not a screen to strip the virtual mouse from.
        ScreenProcessorProvider.registerProvider(CommandWheelScreen.class, VmouseProcessor::new);
    }

    private static final class VmouseProcessor<T extends Screen> extends ScreenProcessor<T> {
        private VmouseProcessor(T screen) {
            super(screen);
        }

        @Override
        public VirtualMouseBehaviour virtualMouseBehaviour() {
            return VirtualMouseBehaviour.ENABLED;
        }
    }
}
