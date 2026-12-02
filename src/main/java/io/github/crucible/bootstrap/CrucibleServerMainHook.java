package io.github.crucible.bootstrap;

import cpw.mods.fml.common.launcher.FMLTweaker;
import net.minecraft.launchwrapper.LaunchClassLoader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.PrintStream;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarInputStream;
import java.util.jar.Manifest;
import java.util.stream.Collectors;

// DO NOT TRY TO LOAD ANY MINECRAFT CLASS FROM HERE, THIS CLASS IS LOADED BEFORE EVERYTHING ON THE SERVER ENTRYPOINT
// Also avoid using streams here
public class CrucibleServerMainHook {
    private static final String[] REPOS = new String[]{
      "https://github.com/juanmuscaria/maven/raw/master/",
      "https://github.com/juanmuscaria/maven/raw/master/ThermosLibs/",
      "https://maven.minecraftforge.net/",
      "https://libraries.minecraft.net/",
      "https://repo.maven.apache.org/maven2/",
      "https://nexus.gtnewhorizons.com/repository/public/"
    };
    private static final Path LIBRARY_ROOT = LibraryManager.LIBRARY_ROOT;
    public static final PrintStream originalOut = System.out;
    public static final PrintStream originalErr = System.err;

    public static void relaunchMain(String[] args) throws Exception {
        System.out.println("[Crucible] Running pre-launch tweaks");

        File injectFile = new File("inject.properties");
        if (!injectFile.exists()) {
            Properties internalProperties = new Properties();
            try {
                internalProperties.load(CrucibleServerMainHook.class.getClassLoader().getResourceAsStream("inject.properties"));
                internalProperties.store(Files.newOutputStream(injectFile.toPath()),
                  "All properties in this file will be injected into System Properties before the server starts. Useful for shared hostings");
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }
        Properties propertiesToInject = new Properties();
        try {
            propertiesToInject.load(new FileReader(injectFile));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        for (Map.Entry<Object, Object> entry : propertiesToInject.entrySet()) {
            System.setProperty((String) entry.getKey(), (String) entry.getValue());
        }

        if(System.getProperty("java.class.loader") == null) {
            System.setProperty("rfb.skipClassLoaderCheck", "true");
        }
        System.setProperty("java.util.logging.manager", "io.github.crucible.JulLogManager");
        if(!Boolean.getBoolean("crucible.skipFixClasspath")) {
            fixClasspathProperty();
        }

        if (!verifyLibraries()) {
            setupLibraries();
            System.out.println("[Crucible] Crucible installed! A restart is required to be able to boot.");
            System.exit(0);
        } else {
            System.out.println("[Crucible] Everything in check, booting the server");
            logBootstrapDiagnostics();
        }
    }

    /**
     * Prints where the security-sensitive bootstrap classes come from. Wrappers such as
     * GravitLauncher's ServerWrapper put their own jars - and an unrelocated gson/authlib - ahead of
     * the server's on the classpath, so knowing which jar actually provides authlib, gson and RFB
     * turns session/auth bugs from guesswork into a one-line answer in the server log.
     */
    private static void logBootstrapDiagnostics() {
        String authlib = "not found";
        String gson = "not found";
        String rfb = "not found";
        for (String entry : bootstrapClasspath()) {
            File file = new File(entry);
            if (!file.isFile() || !entry.toLowerCase(Locale.ROOT).endsWith(".jar")) {
                continue;
            }
            try (JarInputStream jar = new JarInputStream(new FileInputStream(file))) {
                JarEntry jarEntry;
                while ((jarEntry = jar.getNextJarEntry()) != null) {
                    String name = jarEntry.getName();
                    if (name.equals("com/mojang/authlib/Yggdrasil.class") && authlib.equals("not found")) {
                        authlib = file.getName();
                    } else if (name.equals("com/google/gson/Gson.class") && gson.equals("not found")) {
                        gson = file.getName();
                    } else if (name.equals("com/gtnewhorizons/retrofuturabootstrap/MainStartOnFirstThread.class") && rfb.equals("not found")) {
                        rfb = file.getName();
                    }
                }
            } catch (IOException unreadableJar) {
                //not a readable jar, skip it
            }
            if (!authlib.equals("not found") && !gson.equals("not found") && !rfb.equals("not found")) {
                break;
            }
        }
        System.out.println("[Crucible] Boot diagnostics: Java " + System.getProperty("java.version", "?")
            + " (" + System.getProperty("os.arch", "?") + "), authlib from " + authlib
            + ", gson from " + gson + ", RFB from " + rfb);
    }

    private static List<String> bootstrapClasspath() {
        List<String> entries = new ArrayList<>(Arrays.asList(System.getProperty("java.class.path", "").split(File.pathSeparator)));
        try {
            URL location = CrucibleServerMainHook.class.getProtectionDomain().getCodeSource().getLocation();
            if (location != null && location.toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                entries.add(0, Paths.get(location.toURI()).toString());
            }
        } catch (RuntimeException | URISyntaxException noSource) {
            //running from a directory, as in the dev workspace; java.class.path still has the entries
        }
        return entries;
    }


    public static void serverMain(String[] args) {
        if (Boolean.parseBoolean(System.getProperty("crucible.i.know.what.i.am.doing.please.crash.the.server")))
            throw new RuntimeException("crucible.i.know.what.i.am.doing.please.crash.the.server=true! If you say so, crashing the server as you asked!");
    }

    private static boolean verifyLibraries() throws IOException, NoSuchAlgorithmException {
        if (Boolean.parseBoolean(System.getProperty("crucible.skipLibraryVerification"))) {
            System.out.println("[Crucible] Skipping library integrity verification");
            return true;
        }
        if (!Files.isDirectory(LIBRARY_ROOT)) {
            return false;
        }
        return LibraryManager.checkIntegrity(LIBRARY_ROOT, CrucibleMetadata.NEEDED_LIBRARIES);
    }

    private static void setupLibraries() throws InterruptedException {
        System.out.println("[Crucible] Setting up server libraries, it may take a few minutes");
        if (Files.exists(LIBRARY_ROOT) && !Files.isDirectory(LIBRARY_ROOT)) {
            throw new IllegalStateException(String.format("Library root '%s' is a file, aborting startup!", LIBRARY_ROOT.toAbsolutePath()));
        }

        String[] userDefinedRepos = System.getProperty("crucible.libraryRepos", "").split(" ");

        List<String> list = new ArrayList<>();
        for (String[] strings : Arrays.asList(REPOS, userDefinedRepos)) {
            for (String s : strings) {
                if (!s.isEmpty()) {
                    list.add(s);
                }
            }
        }
        LibraryManager.downloadMavenLibraries(LIBRARY_ROOT, list.toArray(new String[0]), CrucibleMetadata.NEEDED_LIBRARIES);
    }

    private static void fixClasspathProperty() {
        String classpathProperty = System.getProperty("java.class.path");
        if (classpathProperty == null) {
            return;
        }
        String[] classpath = classpathProperty.split(File.pathSeparator);
        URL location = CrucibleServerMainHook.class.getProtectionDomain().getCodeSource().getLocation();
        if(location == null || !location.toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
            return;
        }
        try(JarInputStream input = new JarInputStream(location.openStream())){
            Manifest manifest = input.getManifest();
            String classPathFromManifest = (String) manifest.getMainAttributes().get(new Attributes.Name("Class-Path"));
            if (classPathFromManifest == null) {
                return;
            }
            String[] internalClasspath = classPathFromManifest.split(" ");
            //the JVM resolved these against the jar's folder; anyone reading the property resolves them against the working directory
            Path jarFolder = Paths.get(location.toURI()).getParent();
            Set<String> set = new HashSet<>();
            Collections.addAll(set, classpath);
            List<String> allClasspath = new ArrayList<>(classpath.length + internalClasspath.length);
            Collections.addAll(allClasspath, classpath);
            for(String s : internalClasspath) {
                String entry = jarFolder.resolve(s).toString();
                if(!set.contains(entry)) {
                    allClasspath.add(entry);
                }
            }
            System.setProperty("java.class.path", String.join(File.pathSeparator, allClasspath));
        } catch (Throwable e) {
            e.printStackTrace();
        }
    }

    /**
     * Fallback classloader for bootstrap classes that must be visible before FML starts.
     *
     * <p>A plain {@code java -jar} launch resolves the manifest {@code Class-Path} through the system
     * classloader, so {@link #resolveBootstrapClass(ClassLoader, String)} finds RFB and ASM right away.
     * A wrapper that loads this jar into its own classloader breaks that: GravitLauncher's ServerWrapper
     * starts the server through a {@code PublicURLClassLoader} built only from its configured classpath
     * (its LAUNCHER classloader mode), which does not resolve the manifest {@code Class-Path} at all.
     * The fallback loader is assembled from this jar's own location plus the already corrected
     * {@code java.class.path} property, so every library Crucible ships is visible through it.</p>
     */
    private static volatile URLClassLoader wrapperClassLoader;

    /**
     * Resolves a bootstrap class, first through {@code currentLoader} and - if the wrapper that loaded
     * this jar hid the libraries from it - through a loader built from this jar's location and the
     * corrected {@code java.class.path}.
     */
    /**
     * Resolves the FML bootstrap entry point the launch wrapper hands over to.
     *
     * <p>By default this is RetroFuturaBootstrap's {@code MainStartOnFirstThread}. Setting
     * {@code crucible.rfb.enabled=false} - or simply not shipping RFB - falls back to the legacy
     * {@code net.minecraft.launchwrapper.Launch} entry point, which is what vanilla 1.7.10 Forge
     * uses and the safest choice on a plain Java 8 server where RFB adds nothing.</p>
     */
    public static Class<?> resolveBootstrapEntry(ClassLoader currentLoader) throws ClassNotFoundException {
        if (Boolean.parseBoolean(System.getProperty("crucible.rfb.enabled", "true"))) {
            try {
                Class<?> rfb = resolveBootstrapClass(currentLoader, "com.gtnewhorizons.retrofuturabootstrap.MainStartOnFirstThread");
                System.out.println("[Crucible] FML bootstrap entry: RetroFuturaBootstrap");
                return rfb;
            } catch (ClassNotFoundException noRfb) {
                System.out.println("[Crucible] RetroFuturaBootstrap is not visible; falling back to the legacy launchwrapper entry point");
            }
        } else {
            System.out.println("[Crucible] crucible.rfb.enabled=false; using the legacy launchwrapper entry point");
        }
        return resolveBootstrapClass(currentLoader, "net.minecraft.launchwrapper.Launch");
    }

    public static Class<?> resolveBootstrapClass(ClassLoader currentLoader, String name) throws ClassNotFoundException {
        try {
            return Class.forName(name, true, currentLoader);
        } catch (ClassNotFoundException notVisible) {
            try {
                return Class.forName(name, true, buildWrapperClassLoader());
            } catch (ClassNotFoundException stillNotVisible) {
                stillNotVisible.addSuppressed(notVisible);
                throw stillNotVisible;
            }
        }
    }

    private static synchronized URLClassLoader buildWrapperClassLoader() {
        if (wrapperClassLoader != null) {
            return wrapperClassLoader;
        }
        System.out.println("[Crucible] Bootstrap classes are not visible from the current classloader; building a fallback one from the server jar and java.class.path");
        Set<URL> urls = new LinkedHashSet<>();
        try {
            URL location = CrucibleServerMainHook.class.getProtectionDomain().getCodeSource().getLocation();
            if (location != null && location.toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                urls.add(location);
            }
        } catch (RuntimeException noCodeSource) {
            //running from a directory, as in the dev workspace; java.class.path still has the entries
        }
        String classpathProperty = System.getProperty("java.class.path", "");
        for (String entry : classpathProperty.split(File.pathSeparator)) {
            if (entry.isEmpty()) {
                continue;
            }
            try {
                urls.add(Paths.get(entry).toUri().toURL());
            } catch (MalformedURLException badEntry) {
                //not usable as a URL, skip it
            }
        }
        wrapperClassLoader = new URLClassLoader(urls.toArray(new URL[0]), ClassLoader.getSystemClassLoader());
        return wrapperClassLoader;
    }

    public static void restoreStreams() {
        System.setOut(originalOut);
        System.setErr(originalErr);
    }
}