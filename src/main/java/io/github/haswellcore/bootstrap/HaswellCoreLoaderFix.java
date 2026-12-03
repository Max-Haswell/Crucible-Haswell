package io.github.haswellcore.bootstrap;

import io.github.haswellcore.HaswellCoreConfigs;
import net.minecraft.launchwrapper.LaunchClassLoader;

/**
 * HaswellCore - LoaderFix, absorbed into the core (part 1 of 2).
 *
 * <p>Under GravitLauncher's ServerWrapper the session-check pipeline
 * ({@code pro.gravit.launcher.*}) and its websocket service live inside ServerWrapper itself,
 * on the system classpath, while the server's authlib - repacked into the server jars by
 * {@code installAuthlib} - references them from the LaunchWrapper child classloader. Left
 * alone, the child resolves its own shaded copies whose static service holder is never
 * initialised, and session verification fails with "Failed to verify username!".</p>
 *
 * <p>The community mini-mod LoaderFix fixed this with a coremod that (1) delegated
 * {@code pro.gravit.*} and {@code org.apache.logging.log4j.*} to the parent classloader and
 * (2) bridged {@code StdWebSocketService} onto the wrapper's live connection. Part (1) is
 * absorbed here: the same exclusions are registered from {@link HaswellCoremodHook}, which
 * CoreModManager already calls with the live {@link LaunchClassLoader} - so no separate
 * coremod jar is needed, and its "Missing @MCVersion" warning disappears together with the
 * jar. Part (2) is not reproduced yet; keep LoaderFix-1.0.0.jar in mods/ until a login
 * without it is verified (docs/roadmap B.7.11).</p>
 *
 * <p>Everything here is defensive: an exclusion whose package the parent does not provide
 * would turn a loadable class into a {@code ClassNotFoundException}, so each package is only
 * delegated when the parent classloader actually carries it, and any failure is logged and
 * skipped - boot must never die because of glue.</p>
 */
public final class HaswellCoreLoaderFix {

    private HaswellCoreLoaderFix() {
        // Seal
    }

    /** Marker classes whose presence in the parent proves we run under a Gravit ServerWrapper. */
    private static final String[] SERVERWRAPPER_MARKERS = {
        "pro/gravit/launcher/server/ServerWrapper.class",
        "pro/gravit/launcher/base/request/Request.class",
    };

    /**
     * Register the LoaderFix classloader exclusions on {@code classLoader}. No-op (and never
     * throws) when disabled by config, when the parent does not look like a ServerWrapper
     * environment, or when anything else goes wrong.
     *
     * @param classLoader the live LaunchWrapper classloader, as handed to CoreModManager
     */
    public static void install(LaunchClassLoader classLoader) {
        try {
            if (!HaswellCoreConfigs.configs.haswell_loaderfix_enabled) {
                return;
            }
            ClassLoader parent = classLoader.getParent();
            if (parent == null || !hasServerWrapper(parent)) {
                return; // not under ServerWrapper - keep the vanilla delegation behaviour
            }
            classLoader.addClassLoaderExclusion("pro.gravit.");
            // log4j2 only when the parent really provides it: FMLServerTweaker deliberately does
            // not exclude org.apache. on the server path, and an exclusion without a parent-side
            // class would break every log4j2 reference instead of unifying them.
            boolean log4jDelegated = parent.getResource("org/apache/logging/log4j/LogManager.class") != null;
            if (log4jDelegated) {
                classLoader.addClassLoaderExclusion("org.apache.logging.log4j.");
            }
            System.out.println("[HaswellCore] LoaderFix glue: pro.gravit.* delegated to the parent classloader"
                + " (ServerWrapper detected" + (log4jDelegated ? ", log4j2 included" : "") + ")");
        } catch (Throwable glueFailed) {
            System.out.println("[HaswellCore] LoaderFix glue skipped: " + glueFailed);
        }
    }

    private static boolean hasServerWrapper(ClassLoader parent) {
        for (String marker : SERVERWRAPPER_MARKERS) {
            if (parent.getResource(marker) != null) {
                return true;
            }
        }
        return false;
    }
}