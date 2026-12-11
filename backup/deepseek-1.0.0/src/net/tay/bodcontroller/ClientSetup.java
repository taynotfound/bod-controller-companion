package net.tay.bodcontroller;

import com.mojang.logging.LogUtils;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import org.slf4j.Logger;

public final class ClientSetup {
    private static final Logger LOG = LogUtils.getLogger();

    private ClientSetup() {
    }

    public static void onClientSetup(FMLClientSetupEvent event) {
        if (!ModList.get().isLoaded("controlify")) {
            return;
        }
        event.enqueueWork(() -> {
            try {
                ControlifyCompat.register();
            } catch (Throwable t) {
                LOG.warn("Book of Dragons controller companion: could not hook Controlify - book cursor/scroll stays vanilla", t);
            }
        });
    }
}
