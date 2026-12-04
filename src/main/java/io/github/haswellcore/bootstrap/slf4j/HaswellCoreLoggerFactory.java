package io.github.haswellcore.bootstrap.slf4j;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.slf4j.ILoggerFactory;
import org.slf4j.Logger;

/**
 * ILoggerFactory for the HaswellCore SLF4J binding (see
 * org.slf4j.impl.StaticLoggerBinder): hands out {@link HaswellCoreLogger}
 * instances backed by java.util.logging loggers of the same name. Mirrors the
 * official JDK14LoggerFactory of the slf4j-jdk14 binding, including the ROOT
 * logger name mapping.
 */
public class HaswellCoreLoggerFactory implements ILoggerFactory {

    static {
        // ServerWrapper logs through slf4j long before relaunchMain runs, so this binding is the
        // first code that touches java.util.logging - and whoever touches JUL first wins the
        // java.util.logging.manager race. Install the JUL-to-console bridge here, at binding-init
        // time, so those first records print in the HaswellCore [HH:mm:ss] [LEVEL] format instead
        // of JUL's raw two-line SimpleFormatter output. Idempotent; relaunchMain installs it again
        // once log4j2 is loadable, upgrading to the full log4j2-backed bridge. The guard matters:
        // loading JulLogManager itself resolves its log4j2 imports, which fails when log4j2 is not
        // on the class path yet - a binding that fails to load would drop every slf4j log again.
        try {
            io.github.haswellcore.JulLogManager.ensureBridgeInstalled();
        } catch (Throwable julBridgeUnavailable) {
            // log4j2 not loadable - the wrapper's console format stays raw until relaunchMain runs
        }
    }

    private final ConcurrentMap<String, Logger> loggerMap = new ConcurrentHashMap<String, Logger>();

    public Logger getLogger(String name) {
        if (Logger.ROOT_LOGGER_NAME.equals(name)) {
            name = "";
        }
        Logger slf4jLogger = loggerMap.get(name);
        if (slf4jLogger != null) {
            return slf4jLogger;
        }
        java.util.logging.Logger julLogger = java.util.logging.Logger.getLogger(name);
        HaswellCoreLogger newInstance = new HaswellCoreLogger(julLogger);
        Logger oldInstance = loggerMap.putIfAbsent(name, newInstance);
        return oldInstance == null ? newInstance : oldInstance;
    }
}