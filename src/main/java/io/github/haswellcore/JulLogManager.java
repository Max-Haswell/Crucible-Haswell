package io.github.haswellcore;

import org.apache.logging.log4j.message.Message;
import org.apache.logging.log4j.message.MessageFactory;

import java.text.MessageFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.logging.Level;
import java.util.logging.LogManager;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
/**
 * Backport and simplify log4j2-jul
 */
public class JulLogManager extends LogManager {

    @Override
    public boolean addLogger(Logger logger) {
        return false;
    }

    @Override
    public Logger getLogger(String name) {
        try {
            return new JulToLog4jLogger(name);
        } catch (Throwable e) {
            return new JulNoopLogger(name);
        }
    }

    /**
     * JUL level to log4j2 level mapping, shared by the per-logger bridge
     * ({@link JulToLog4jLogger}) and the root-handler fallback
     * ({@link JulToLog4jHandler}).
     */
    public static org.apache.logging.log4j.Level convertLevel(Level level) {
        if(level == Level.ALL) {
            return org.apache.logging.log4j.Level.ALL;
        }
        if(level == Level.FINEST || level == Level.FINER) {
            return org.apache.logging.log4j.Level.TRACE;
        }
        if(level == Level.FINE) {
            return org.apache.logging.log4j.Level.DEBUG;
        }
        if(level == Level.INFO) {
            return org.apache.logging.log4j.Level.INFO;
        }
        if(level == Level.WARNING) {
            return org.apache.logging.log4j.Level.WARN;
        }
        if(level == Level.SEVERE) {
            return org.apache.logging.log4j.Level.ERROR;
        }
        return org.apache.logging.log4j.Level.TRACE;
    }

    public static class JulNoopLogger extends Logger {

        protected JulNoopLogger(String name) {
            super(name, null);
        }
    }

    public static class JulToLog4jLogger extends Logger {
        private final org.apache.logging.log4j.Logger logger;

        public JulToLog4jLogger(String name) {
            super(name, null);
            this.logger = org.apache.logging.log4j.LogManager.getLogger(name);
        }

        @Override
        public void log(LogRecord record) {
            final org.apache.logging.log4j.Level level = convertLevel(record.getLevel());
            final Object[] parameters = record.getParameters();
            final MessageFactory messageFactory = logger.getMessageFactory();
            final Message message = parameters == null
                    ? messageFactory.newMessage(record.getMessage())
                    : messageFactory.newMessage(record.getMessage(), parameters);
            final Throwable thrown = record.getThrown();
            logger.log(level, null, message, thrown);
        }

        @Override
        public boolean isLoggable(Level level) {
            return logger.isEnabled(convertLevel(level));
        }

        @Override
        public String getName() {
            return super.getName();
        }

        @Override
        public Level getLevel() {
            return super.getLevel();
        }

        @Override
        public void setLevel(Level newLevel) throws SecurityException {
            super.setLevel(newLevel);
        }

        @Override
        public void setParent(final Logger parent) {
            logger.warn("Logger.setParent() not supported by jul-to-log4j LogManager. Logs may be broken");
        }

        @Override
        public Logger getParent() {
            final org.apache.logging.log4j.core.Logger parent = ((org.apache.logging.log4j.core.Logger)logger).getParent();
            return parent == null ? null : Logger.getLogger(parent.getName());
        }

        @Override
        public void log(final Level level, final String msg) {
            logger.log(convertLevel(level), msg);
        }

        @Override
        public void log(final Level level, final String msg, final Object param1) {
            logger.log(convertLevel(level), msg, param1);
        }

        @Override
        public void log(final Level level, final String msg, final Object[] params) {
            logger.log(convertLevel(level), msg, params);
        }

        @Override
        public void log(final Level level, final String msg, final Throwable thrown) {
            logger.log(convertLevel(level), msg, thrown);
        }

        @Override
        public void logp(final Level level, final String sourceClass, final String sourceMethod, final String msg) {
            log(level, msg);
        }

        @Override
        public void logp(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String msg,
                final Object param1) {
            log(level, msg, param1);
        }

        @Override
        public void logp(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String msg,
                final Object[] params) {
            log(level, msg, params);
        }

        @Override
        public void logp(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String msg,
                final Throwable thrown) {
            log(level, msg, thrown);
        }

        @Override
        public void logrb(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String bundleName,
                final String msg) {
            log(level, msg);
        }

        @Override
        public void logrb(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String bundleName,
                final String msg,
                final Object param1) {
            log(level, msg, param1);
        }

        @Override
        public void logrb(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String bundleName,
                final String msg,
                final Object[] params) {
            log(level, msg, params);
        }

        @Override
        public void logrb(
                final Level level,
                final String sourceClass,
                final String sourceMethod,
                final String bundleName,
                final String msg,
                final Throwable thrown) {
            log(level, msg, thrown);
        }

        @Override
        public void throwing(final String sourceClass, final String sourceMethod, final Throwable thrown) {
            logger.throwing(thrown);
        }

        @Override
        public void severe(final String msg) {
            logger.log(org.apache.logging.log4j.Level.ERROR, null, msg);
        }

        @Override
        public void warning(final String msg) {
            logger.log(org.apache.logging.log4j.Level.WARN, null, msg);
        }

        @Override
        public void info(final String msg) {
            logger.log(org.apache.logging.log4j.Level.INFO, null, msg);
        }

        @Override
        public void config(final String msg) {
            logger.log(org.apache.logging.log4j.Level.INFO, null, msg);
        }

        @Override
        public void fine(final String msg) {
            logger.log(org.apache.logging.log4j.Level.DEBUG, null, msg);
        }

        @Override
        public void finer(final String msg) {
            logger.log(org.apache.logging.log4j.Level.TRACE, null, msg);
        }

        @Override
        public void finest(final String msg) {
            logger.log(org.apache.logging.log4j.Level.TRACE, null, msg);
        }
    }

    /**
     * Fallback for wrappers that initialize java.util.logging before this jar gets a chance to
     * set {@code java.util.logging.manager} - GravitLauncher's ServerWrapper does exactly that,
     * so the property-based bridge never activates and the default logistics keeps printing
     * through the root ConsoleHandler: SimpleFormatter's two-line, locale-dependent records
     * ("дек 03, 2026 8:30:43 PM org.bukkit.Bukkit setServer" + "INFO: ...") on stderr, which
     * interleave badly with the [HH:mm:ss] [LEVEL] console. The bootstrap
     * (HaswellCoreServerMainHook#ensureJulBridgeFallback) attaches this handler to the root
     * logger in that case; every record is forwarded to log4j2 - the same sink the bridge uses -
     * so the line comes out in the one console format and also lands in logs/latest.log.
     */
    public static final class JulToLog4jHandler extends java.util.logging.Handler {

        @Override
        public void publish(LogRecord record) {
            try {
                String name = record.getLoggerName();
                if (name == null || name.isEmpty()) {
                    // root-logger records (WorldGuard logs through Logger.getGlobal()) keep a
                    // readable name instead of the empty log4j2 root
                    name = "Minecraft";
                }
                org.apache.logging.log4j.Logger target = org.apache.logging.log4j.LogManager.getLogger(name);
                Object[] parameters = record.getParameters();
                MessageFactory messageFactory = target.getMessageFactory();
                Message message = parameters == null
                        ? messageFactory.newMessage(record.getMessage())
                        : messageFactory.newMessage(record.getMessage(), parameters);
                target.log(convertLevel(record.getLevel()), null, message, record.getThrown());
            } catch (Throwable log4jUnavailable) {
                // log4j2 cannot take the record (not loadable yet) - print it directly in the
                // console format so it is neither dropped nor shown in the raw JUL two-line form
                try {
                    System.out.println(formatDirect(record));
                } catch (Throwable consoleUnavailable) {
                    // nothing left to try
                }
            }
        }

        private static String formatDirect(LogRecord record) {
            StringBuilder line = new StringBuilder()
                    .append('[').append(new SimpleDateFormat("HH:mm:ss").format(new Date(record.getMillis()))).append("] ")
                    .append('[').append(convertLevel(record.getLevel()).name()).append("] ");
            String message = record.getMessage() == null ? "" : record.getMessage();
            Object[] parameters = record.getParameters();
            if (parameters != null && parameters.length > 0) {
                try {
                    message = MessageFormat.format(message, parameters);
                } catch (RuntimeException badPattern) {
                    // keep the raw pattern rather than lose the record
                }
            }
            line.append(message);
            if (record.getThrown() != null) {
                line.append(' ').append(record.getThrown());
            }
            return line.toString();
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }
}
