package io.github.haswellcore.bootstrap;

import io.github.haswellcore.HaswellCoreConfigs;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * HaswellCore - LoaderFix, absorbed into the core (both parts).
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
 * (2) installed a {@link Bridge} proxy into the child copy of the launcher's {@code Request}
 * class, forwarding every call to the wrapper's live service while converting arguments and
 * results across the two classloaders. Both parts live here now: the exclusions are registered
 * from {@link HaswellCoremodHook}, which CoreModManager already calls with the live
 * {@link LaunchClassLoader}, and the proxy is installed from a daemon thread a couple of
 * seconds later - the same rhythm as the original coremod (exclusions at class-init, sync
 * 2s after {@code injectData}). No separate coremod jar is needed, and its "Missing
 * @MCVersion" warning disappears together with the jar.</p>
 *
 * <p>Everything here is defensive: an exclusion whose package the parent does not provide
 * would turn a loadable class into a {@code ClassNotFoundException}, so each package is only
 * delegated when the parent classloader actually carries it; the sync only runs when the two
 * classloaders really hold different {@code Request} classes; and any failure is logged and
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

    /** Known layouts of the launcher's static request holder, oldest first. */
    private static final String[] REQUEST_CLASSES = {
        "pro.gravit.launcher.request.Request",
        "pro.gravit.launcher.base.request.Request",
    };

    /** {@code sun.misc.Unsafe.theUnsafe}, used to allocate instances without a constructor. */
    private static Object unsafe;
    private static Method allocMethod;

    static {
        try {
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            Field theUnsafe = unsafeClass.getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            unsafe = theUnsafe.get(null);
            allocMethod = unsafeClass.getMethod("allocateInstance", Class.class);
        } catch (Throwable unavailable) {
            System.out.println("[HaswellCore] LoaderFix: unsafe unavailable: " + unavailable);
        }
    }

    /**
     * Register the LoaderFix classloader exclusions and schedule the request-service bridge.
     * No-op (and never throws) when disabled by config, when the parent does not look like a
     * ServerWrapper environment, or when anything else goes wrong.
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
            System.out.println("[HaswellCore] LoaderFix: exclusions registered (pro.gravit.*"
                + (log4jDelegated ? ", org.apache.logging.log4j.*" : "") + ") - ServerWrapper detected");
            // Same rhythm as the original coremod: injectData started a daemon thread that
            // synced the request service two seconds later, once ServerWrapper had initialised it.
            Thread sync = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Thread.sleep(2000L);
                        syncRequestService();
                    } catch (Throwable delayedFailed) {
                        System.out.println("[HaswellCore] LoaderFix: delayed sync failed: " + delayedFailed);
                    }
                }
            }, "HaswellCore-LoaderFixSync");
            sync.setDaemon(true);
            sync.start();
        } catch (Throwable glueFailed) {
            System.out.println("[HaswellCore] LoaderFix: glue skipped: " + glueFailed);
        }
    }

    /**
     * Copies the wrapper's live request service into the game classloader's copy of the
     * launcher's static {@code Request} holder, through a {@link Bridge} proxy that converts
     * arguments and results between the two classloaders. Mirrors LoaderFix.syncRequestService.
     */
    private static void syncRequestService() {
        try {
            ClassLoader sys = ClassLoader.getSystemClassLoader();
            Class<?> sysRequest = null;
            Class<?> gameRequest = null;
            for (String candidate : REQUEST_CLASSES) {
                try {
                    Class<?> inSys = sys.loadClass(candidate);
                    Class<?> inGame = Launch.classLoader.loadClass(candidate);
                    if (inSys != inGame) {
                        sysRequest = inSys;
                        gameRequest = inGame;
                        break;
                    }
                } catch (ClassNotFoundException missing) {
                    // not this layout - try the next known one
                }
            }
            if (sysRequest == null) {
                System.out.println("[HaswellCore] LoaderFix: Request class identical or absent in both loaders"
                    + " - nothing to do");
                return;
            }
            Field sysField = sysRequest.getDeclaredField("requestService");
            sysField.setAccessible(true);
            Object service = sysField.get(null);
            if (service == null) {
                Thread.sleep(1000L);
                service = sysField.get(null);
            }
            if (service == null) {
                System.out.println("[HaswellCore] LoaderFix: wrapper service still null");
                return;
            }
            System.out.println("[HaswellCore] LoaderFix: wrapper service impl: " + service.getClass().getName());
            for (Method method : service.getClass().getMethods()) {
                if (method.getName().startsWith("request")) {
                    System.out.println("[HaswellCore] LoaderFix:   has " + method.getName()
                        + "/" + method.getParameterTypes().length);
                }
            }
            Field gameField = gameRequest.getDeclaredField("requestService");
            gameField.setAccessible(true);
            Object proxy = Proxy.newProxyInstance(Launch.classLoader, new Class[]{gameField.getType()},
                new Bridge(service, sys, Launch.classLoader));
            gameField.set(null, proxy);
            System.out.println("[HaswellCore] LoaderFix: proxy installed");
        } catch (Throwable syncFailed) {
            System.out.println("[HaswellCore] LoaderFix: sync failed: " + syncFailed);
            dump(syncFailed);
        }
    }

    /** Prints a throwable and up to twelve causes, the way the original LoaderFix did. */
    private static void dump(Throwable thrown) {
        for (int i = 0; thrown != null && i < 12; i++) {
            System.out.println("[HaswellCore] LoaderFix: cause[" + i + "]: " + thrown.getClass().getName()
                + ": " + thrown.getMessage());
            thrown.printStackTrace(System.out);
            thrown = thrown.getCause();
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

    /**
     * Cross-classloader bridge: implements the game-side request-service interface and forwards
     * every call to the wrapper's live service object, converting arguments (game -> sys) and
     * the result (sys -> game) field by field. Mirrors LoaderFixCore$Bridge.
     */
    static final class Bridge implements InvocationHandler {
        private final Object target;
        private final ClassLoader sys;
        private final ClassLoader game;

        Bridge(Object target, ClassLoader sys, ClassLoader game) {
            this.target = target;
            this.sys = sys;
            this.game = game;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if (name.equals("toString")) {
                return "LoaderFixBridge";
            }
            if (name.equals("hashCode")) {
                return Integer.valueOf(System.identityHashCode(proxy));
            }
            if (name.equals("equals")) {
                Object other = (args != null && args.length > 0) ? args[0] : null;
                return Boolean.valueOf(proxy == other);
            }
            System.out.println("[HaswellCore] LoaderFix: >>> invoke " + name + " argc="
                + (args == null ? 0 : args.length));
            int argc = args == null ? 0 : args.length;
            try {
                Method targetMethod = null;
                for (Method candidate : target.getClass().getMethods()) {
                    if (candidate.getName().equals(name) && candidate.getParameterTypes().length == argc) {
                        targetMethod = candidate;
                        break;
                    }
                }
                if (targetMethod == null) {
                    throw new NoSuchMethodException(name + "/" + argc);
                }
                targetMethod.setAccessible(true);
                Object[] converted = null;
                if (args != null) {
                    converted = new Object[argc];
                    for (int i = 0; i < argc; i++) {
                        System.out.println("[HaswellCore] LoaderFix:   arg[" + i + "]=" + cls(args[i])
                            + " -> param " + targetMethod.getParameterTypes()[i].getName());
                        converted[i] = conv(args[i], game, sys);
                    }
                }
                System.out.println("[HaswellCore] LoaderFix:   forwarding to wrapper");
                Object result = targetMethod.invoke(target, converted);
                System.out.println("[HaswellCore] LoaderFix:   wrapper returned " + cls(result));
                Object back = conv(result, sys, game);
                System.out.println("[HaswellCore] LoaderFix: <<< " + name + " ok -> " + cls(back));
                return back;
            } catch (InvocationTargetException wrapped) {
                System.out.println("[HaswellCore] LoaderFix: !!! target threw in " + name);
                dump(wrapped.getTargetException());
                throw new RuntimeException("LoaderFix: target threw " + name, wrapped.getTargetException());
            } catch (Throwable bridgeError) {
                System.out.println("[HaswellCore] LoaderFix: !!! bridge error in " + name);
                dump(bridgeError);
                throw new RuntimeException("LoaderFix: bridge error " + name, bridgeError);
            }
        }

        private static String cls(Object value) {
            return value == null ? "null" : value.getClass().getName();
        }

        /**
         * Rebuilds {@code value} in the {@code to} classloader: null, UUIDs and com.sun types
         * pass through; arrays, enums, maps and lists are rebuilt element-wise; anything else is
         * copied field by field (instances made through {@link #alloc}). Mirrors LoaderFixCore
         * $Bridge.conv.
         */
        private static Object conv(Object value, ClassLoader from, ClassLoader to) {
            if (value == null) {
                return null;
            }
            Class<?> type = value.getClass();
            if (type == UUID.class) {
                return value;
            }
            String name = type.getName();
            if (name.startsWith("com.sun.")) {
                return value;
            }
            try {
                if (type.isArray()) {
                    Class<?> component = type.getComponentType();
                    if (component.isPrimitive() || component == String.class) {
                        return value;
                    }
                    Object[] source = (Object[]) value;
                    Object[] target = (Object[]) java.lang.reflect.Array.newInstance(
                        to.loadClass(component.getName()), source.length);
                    for (int i = 0; i < source.length; i++) {
                        target[i] = conv(source[i], from, to);
                    }
                    return target;
                }
                if (type.isEnum()) {
                    return enumValueOf(to.loadClass(name), value);
                }
                if (value instanceof Map) {
                    Map<Object, Object> out = new HashMap<Object, Object>();
                    for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                        out.put(conv(entry.getKey(), from, to), conv(entry.getValue(), from, to));
                    }
                    return out;
                }
                if (value instanceof List) {
                    List<Object> out = new ArrayList<Object>();
                    for (Object element : (List<?>) value) {
                        out.add(conv(element, from, to));
                    }
                    return out;
                }
                Class<?> targetClass = to.loadClass(name);
                Object result = alloc(targetClass);
                Class<?> sourceClass = type;
                Class<?> targetSoFar = targetClass;
                while (sourceClass != null && sourceClass != Object.class && targetSoFar != null) {
                    for (Field field : sourceClass.getDeclaredFields()) {
                        if (Modifier.isStatic(field.getModifiers())) {
                            continue;
                        }
                        field.setAccessible(true);
                        Field targetField;
                        try {
                            targetField = targetSoFar.getDeclaredField(field.getName());
                        } catch (NoSuchFieldException absent) {
                            continue;
                        }
                        targetField.setAccessible(true);
                        try {
                            targetField.set(result, conv(field.get(value), from, to));
                        } catch (Throwable fieldFailed) {
                            System.out.println("[HaswellCore] LoaderFix:   skip field " + name + "#"
                                + field.getName() + ": " + fieldFailed);
                        }
                    }
                    sourceClass = sourceClass.getSuperclass();
                    targetSoFar = targetSoFar.getSuperclass();
                }
                return result;
            } catch (Throwable conversionFailed) {
                System.out.println("[HaswellCore] LoaderFix:   conv fail " + name + ": " + conversionFailed);
                return null;
            }
        }

        /** Raw-typed enum lookup: the target enum class comes from the other classloader. */
        @SuppressWarnings({"rawtypes", "unchecked"})
        private static Object enumValueOf(Class<?> type, Object enumValue) {
            Class raw = type;
            return Enum.valueOf(raw, ((Enum) enumValue).name());
        }

        /** Instantiates without relying on a usable public constructor: default ctor, else Unsafe. */
        private static Object alloc(Class<?> type) throws Exception {
            try {
                Constructor<?> ctor = type.getDeclaredConstructor();
                ctor.setAccessible(true);
                return ctor.newInstance();
            } catch (NoSuchMethodException noDefaultCtor) {
                if (unsafe != null) {
                    return allocMethod.invoke(unsafe, type);
                }
                throw noDefaultCtor;
            }
        }
    }
}