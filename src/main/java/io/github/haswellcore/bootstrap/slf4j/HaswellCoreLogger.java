package io.github.haswellcore.bootstrap.slf4j;

import java.util.logging.Level;

import org.slf4j.helpers.FormattingTuple;
import org.slf4j.helpers.MarkerIgnoringBase;
import org.slf4j.helpers.MessageFormatter;

/**
 * SLF4J Logger backed by java.util.logging, part of the HaswellCore SLF4J
 * binding (see org.slf4j.impl.StaticLoggerBinder). The marker-aware overloads
 * come from {@link MarkerIgnoringBase}; only the base methods live here. Level
 * mapping and formatting follow the official slf4j-jdk14 binding of the 1.7
 * line: TRACE-&gt;FINEST, DEBUG-&gt;FINE, INFO-&gt;INFO, WARN-&gt;WARNING,
 * ERROR-&gt;SEVERE, and {} placeholders are resolved with slf4j's own
 * MessageFormatter (a trailing Throwable argument is attached to the record).
 */
public final class HaswellCoreLogger extends MarkerIgnoringBase {

    private static final long serialVersionUID = 1L;

    private final transient java.util.logging.Logger julLogger;

    HaswellCoreLogger(java.util.logging.Logger julLogger) {
        this.julLogger = julLogger;
        this.name = julLogger.getName();
    }

    private void log(Level level, String msg, Throwable t) {
        if (t != null) {
            julLogger.log(level, msg, t);
        } else {
            julLogger.log(level, msg);
        }
    }

    public boolean isTraceEnabled() {
        return julLogger.isLoggable(Level.FINEST);
    }

    public void trace(String msg) {
        if (isTraceEnabled()) {
            log(Level.FINEST, msg, null);
        }
    }

    public void trace(String format, Object arg) {
        if (isTraceEnabled()) {
            FormattingTuple ft = MessageFormatter.format(format, arg);
            log(Level.FINEST, ft.getMessage(), ft.getThrowable());
        }
    }

    public void trace(String format, Object arg1, Object arg2) {
        if (isTraceEnabled()) {
            FormattingTuple ft = MessageFormatter.format(format, arg1, arg2);
            log(Level.FINEST, ft.getMessage(), ft.getThrowable());
        }
    }

    public void trace(String format, Object... argArray) {
        if (isTraceEnabled()) {
            FormattingTuple ft = MessageFormatter.arrayFormat(format, argArray);
            log(Level.FINEST, ft.getMessage(), ft.getThrowable());
        }
    }

    public void trace(String msg, Throwable t) {
        if (isTraceEnabled()) {
            log(Level.FINEST, msg, t);
        }
    }

    public boolean isDebugEnabled() {
        return julLogger.isLoggable(Level.FINE);
    }

    public void debug(String msg) {
        if (isDebugEnabled()) {
            log(Level.FINE, msg, null);
        }
    }

    public void debug(String format, Object arg) {
        if (isDebugEnabled()) {
            FormattingTuple ft = MessageFormatter.format(format, arg);
            log(Level.FINE, ft.getMessage(), ft.getThrowable());
        }
    }

    public void debug(String format, Object arg1, Object arg2) {
        if (isDebugEnabled()) {
            FormattingTuple ft = MessageFormatter.format(format, arg1, arg2);
            log(Level.FINE, ft.getMessage(), ft.getThrowable());
        }
    }

    public void debug(String format, Object... argArray) {
        if (isDebugEnabled()) {
            FormattingTuple ft = MessageFormatter.arrayFormat(format, argArray);
            log(Level.FINE, ft.getMessage(), ft.getThrowable());
        }
    }

    public void debug(String msg, Throwable t) {
        if (isDebugEnabled()) {
            log(Level.FINE, msg, t);
        }
    }

    public boolean isInfoEnabled() {
        return julLogger.isLoggable(Level.INFO);
    }

    public void info(String msg) {
        if (isInfoEnabled()) {
            log(Level.INFO, msg, null);
        }
    }

    public void info(String format, Object arg) {
        if (isInfoEnabled()) {
            FormattingTuple ft = MessageFormatter.format(format, arg);
            log(Level.INFO, ft.getMessage(), ft.getThrowable());
        }
    }

    public void info(String format, Object arg1, Object arg2) {
        if (isInfoEnabled()) {
            FormattingTuple ft = MessageFormatter.format(format, arg1, arg2);
            log(Level.INFO, ft.getMessage(), ft.getThrowable());
        }
    }

    public void info(String format, Object... argArray) {
        if (isInfoEnabled()) {
            FormattingTuple ft = MessageFormatter.arrayFormat(format, argArray);
            log(Level.INFO, ft.getMessage(), ft.getThrowable());
        }
    }

    public void info(String msg, Throwable t) {
        if (isInfoEnabled()) {
            log(Level.INFO, msg, t);
        }
    }

    public boolean isWarnEnabled() {
        return julLogger.isLoggable(Level.WARNING);
    }

    public void warn(String msg) {
        if (isWarnEnabled()) {
            log(Level.WARNING, msg, null);
        }
    }

    public void warn(String format, Object arg) {
        if (isWarnEnabled()) {
            FormattingTuple ft = MessageFormatter.format(format, arg);
            log(Level.WARNING, ft.getMessage(), ft.getThrowable());
        }
    }

    public void warn(String format, Object arg1, Object arg2) {
        if (isWarnEnabled()) {
            FormattingTuple ft = MessageFormatter.format(format, arg1, arg2);
            log(Level.WARNING, ft.getMessage(), ft.getThrowable());
        }
    }

    public void warn(String format, Object... argArray) {
        if (isWarnEnabled()) {
            FormattingTuple ft = MessageFormatter.arrayFormat(format, argArray);
            log(Level.WARNING, ft.getMessage(), ft.getThrowable());
        }
    }

    public void warn(String msg, Throwable t) {
        if (isWarnEnabled()) {
            log(Level.WARNING, msg, t);
        }
    }

    public boolean isErrorEnabled() {
        return julLogger.isLoggable(Level.SEVERE);
    }

    public void error(String msg) {
        if (isErrorEnabled()) {
            log(Level.SEVERE, msg, null);
        }
    }

    public void error(String format, Object arg) {
        if (isErrorEnabled()) {
            FormattingTuple ft = MessageFormatter.format(format, arg);
            log(Level.SEVERE, ft.getMessage(), ft.getThrowable());
        }
    }

    public void error(String format, Object arg1, Object arg2) {
        if (isErrorEnabled()) {
            FormattingTuple ft = MessageFormatter.format(format, arg1, arg2);
            log(Level.SEVERE, ft.getMessage(), ft.getThrowable());
        }
    }

    public void error(String format, Object... argArray) {
        if (isErrorEnabled()) {
            FormattingTuple ft = MessageFormatter.arrayFormat(format, argArray);
            log(Level.SEVERE, ft.getMessage(), ft.getThrowable());
        }
    }

    public void error(String msg, Throwable t) {
        if (isErrorEnabled()) {
            log(Level.SEVERE, msg, t);
        }
    }
}