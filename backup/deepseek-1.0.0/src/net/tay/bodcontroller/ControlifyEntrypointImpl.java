package net.tay.bodcontroller;

import dev.isxander.controlify.api.ControlifyApi;
import dev.isxander.controlify.api.entrypoint.ControlifyEntrypoint;
import dev.isxander.controlify.api.entrypoint.InitContext;
import dev.isxander.controlify.api.entrypoint.PreInitContext;

/**
 * Registered through {@code META-INF/services}. Controlify runs {@code onControlifyPreInit} before
 * it locks its binding registry, which is the only window in which a mod may add its own bindings.
 * Registering from client setup instead would race the lock and throw.
 *
 * This class implements a Controlify interface, so it is only ever loaded by Controlify's
 * ServiceLoader lookup - installing without Controlify never touches it.
 */
public final class ControlifyEntrypointImpl implements ControlifyEntrypoint {
    @Override
    public void onControlifyPreInit(PreInitContext context) {
        try {
            ControlifyActions.register(context.bindings());
        } catch (Throwable t) {
            // A Controlify API change only costs the extra dragon buttons, never the launch.
            org.slf4j.LoggerFactory.getLogger("bod_controller_companion")
                    .warn("could not register dragon controller bindings", t);
        }
    }

    @Override
    public void onControlifyInit(InitContext context) {
    }

    @Override
    public void onControllersDiscovered(ControlifyApi api) {
    }
}
