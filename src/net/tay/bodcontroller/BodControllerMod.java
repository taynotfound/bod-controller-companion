package net.tay.bodcontroller;

import com.mojang.logging.LogUtils;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

/**
 * Book of Dragons: Controller Companion.
 *
 * A separate mod that adds controller (and touch-friendly) support to Book of Dragons and
 * FAUNA Engine without modifying either jar. Because it never patches the original mod files,
 * updating Book of Dragons / FAUNA Engine does not undo it: just replace the mods as usual.
 */
@Mod(BodControllerMod.MOD_ID)
public final class BodControllerMod {
    public static final String MOD_ID = "bod_controller_companion";
    private static final Logger LOG = LogUtils.getLogger();

    public BodControllerMod(IEventBus modBus) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            try {
                ClientBootstrap.init(modBus);
                LOG.info("Book of Dragons: Controller Companion active");
            } catch (Throwable t) {
                LOG.warn("Book of Dragons controller companion could not start - running without it", t);
            }
        }
    }
}
