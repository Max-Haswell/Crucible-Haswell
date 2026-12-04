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