package net.tay.bodcontroller;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/** Client-only wiring. Loaded only from a client, never on a dedicated server. */
public final class ClientBootstrap {
    private static final Logger LOG = LogUtils.getLogger();

    private ClientBootstrap() {
    }

    public static void init(IEventBus modBus) {
        try {
            BodConfig.load();
        } catch (Throwable t) {
            LOG.warn("Book of Dragons controller companion: could not load config", t);
        }

        modBus.addListener(FMLClientSetupEvent.class, ClientSetup::onClientSetup);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ClientTickEvent.Post.class, ClientEvents::onClientTickStart);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ClientTickEvent.Post.class, ClientEvents::onClientTickEnd);

        registerConfigScreen();

        LOG.info("Book of Dragons: Controller Companion active (Controlify: {}, Cloth Config: {})",
                ModList.get().isLoaded("controlify"), ModList.get().isLoaded("cloth_config"));
    }

    /**
     * Adds a settings button to this mod's entry in the mod list. Guarded by a mod-list check and
     * wrapped in a catch so a Cloth Config API change costs the GUI, never the launch.
     */
    private static void registerConfigScreen() {
        if (!ModList.get().isLoaded("cloth_config")) {
            LOG.info("Book of Dragons controller companion: Cloth Config missing, "
                    + "settings stay in config/bod_controller_companion.json");
            return;
        }
        try {
            ModLoadingContext.get().registerExtensionPoint(IConfigScreenFactory.class,
                    () -> (container, parent) -> BodConfigScreen.create(parent));
        } catch (Throwable t) {
            LOG.warn("Book of Dragons controller companion: could not register the settings screen", t);
        }
    }
}
