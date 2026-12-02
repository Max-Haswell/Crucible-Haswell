package io.github.haswell.bootstrap;

import cpw.mods.fml.common.launcher.FMLTweaker;
import net.minecraft.launchwrapper.LaunchClassLoader;

import java.io.File;

public class HaswellCoremodHook {
    // Too lazy for a coremod
    public static void coremodHandleLaunch(File mcDir, LaunchClassLoader classLoader, FMLTweaker tweaker) {
        classLoader.addClassLoaderExclusion("io.github.haswell.bootstrap.");
        try {
            // Ensure our config is loaded way before everything that may need it
            Class.forName("io.github.haswell.HaswellConfigs", true, classLoader);
        } catch (ClassNotFoundException e) {
            throw new RuntimeException(e);
        }
        
        classLoader.registerTransformer("io.github.haswell.patches.StreamsTransformer");
        classLoader.registerTransformer("thermos.ThermosClassTransformer");
    }
}
