package org.slf4j.impl;

import org.slf4j.ILoggerFactory;
import org.slf4j.spi.LoggerFactoryBinder;

/**
 * SLF4J 1.6-1.8 binding shipped inside the HaswellCore jar.
 *
 * GravitLauncher's ServerWrapper runs slf4j-api without any binding on the class
 * path, so every start logged:
 *
 *   SLF4J: Failed to load class "org.slf4j.impl.StaticLoggerBinder".
 *   SLF4J: Defaulting to no-operation (NOP) logger implementation
 *
 * and every slf4j logging call from the wrapper and its libraries was silently
 * dropped. The published slf4j-api artifact contains no org/slf4j/impl classes at
 * all, so a binding has to come from some other jar on the same class path, and
 * ServerWrapper's own fat jar excludes org/slf4j/** on purpose. HaswellCore runs
 * on that very class path (java -cp ServerWrapper.jar:HaswellCore-....jar ...), so
 * providing the binding here fixes the warning at its source instead of hiding
 * it: slf4j finds this class, calls getSingleton(), and routes its logging to
 * java.util.logging through HaswellCoreLoggerFactory.
 *
 * The shape follows the official slf4j-jdk14 binding of the 1.7 line:
 * getSingleton() for slf4j 1.6+/1.7/1.8, a public no-arg constructor in addition
 * (older lookup paths instantiate the binder directly), and REQUESTED_API_VERSION
 * copied from the official binding ("1.6.99") because that value is accepted
 * across 1.6-1.8. If a future wrapper moves to slf4j 2.x, this class is simply
 * ignored there (2.x uses ServiceLoader) and no warning of either kind remains.
 */
public class StaticLoggerBinder implements LoggerFactoryBinder {

    private static final StaticLoggerBinder SINGLETON = new StaticLoggerBinder();

    public static String REQUESTED_API_VERSION = "1.6.99"; // !final

    private final ILoggerFactory loggerFactory;

    public StaticLoggerBinder() {
        loggerFactory = new io.github.haswellcore.bootstrap.slf4j.HaswellCoreLoggerFactory();
    }

    public static final StaticLoggerBinder getSingleton() {
        return SINGLETON;
    }

    public ILoggerFactory getLoggerFactory() {
        return loggerFactory;
    }

    public String getLoggerFactoryClassStr() {
        return io.github.haswellcore.bootstrap.slf4j.HaswellCoreLoggerFactory.class.getName();
    }
}