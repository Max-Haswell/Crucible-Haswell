package io.github.haswellcore.bootstrap;

import cpw.mods.fml.common.launcher.FMLTweaker;
import net.minecraft.launchwrapper.LaunchClassLoader;

import java.io.File;

public class HaswellCoremodHook {
    // Too lazy for a coremod
    public static void coremodHandleLaunch(File mcDir, LaunchClassLoader classLoader, FMLTweaker tweaker) {
        classLoader.addClassLoaderExclusion("io.github.haswellcore.bootstrap.");
        try {
            // Ensure our config is loaded way before everything that may need it
            Class.forName("io.github.haswellcore.HaswellCoreConfigs", true, classLoader);
        } catch (ClassNotFoundException e) {
            throw new RuntimeException(e);
        }

        // HaswellCore - LoaderFix absorbed into the core: delegate the GravitLauncher request
        // pipeline (and log4j2 when the parent provides it) to the parent classloader, so the
        // server authlib reaches ServerWrapper's live session-check connection.
        HaswellCoreLoaderFix.install(classLoader);

        classLoader.registerTransformer("io.github.haswellcore.patches.StreamsTransformer");
        classLoader.registerTransformer("thermos.ThermosClassTransformer");
    }
}
