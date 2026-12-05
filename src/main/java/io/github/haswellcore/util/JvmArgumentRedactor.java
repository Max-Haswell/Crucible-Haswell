package io.github.haswellcore.util;

import java.util.List;
import java.util.Locale;

/**
 * Formats JVM startup arguments for diagnostics without printing values that look like secrets.
 * This is a conservative heuristic, not a guarantee that every private value is recognized.
 */
public final class JvmArgumentRedactor {
    private static final String[] SENSITIVE_MARKERS = {
            "password", "passwd", "pwd", "token", "secret", "credential", "authorization", "auth",
            "api_key", "api-key", "access_key", "access-key", "private_key", "private-key",
            "storepass", "keypass", "bearer"
    };

    private JvmArgumentRedactor() {
    }

    public static String formatArguments(List<String> arguments) {
        if (arguments == null || arguments.isEmpty()) {
            return "(none)";
        }

        StringBuilder formatted = new StringBuilder();
        for (String argument : arguments) {
            if (argument == null || argument.isEmpty()) {
                continue;
            }
            if (formatted.length() > 0) {
                formatted.append(' ');
            }
            formatted.append(redactArgument(argument));
        }
        return formatted.length() == 0 ? "(none)" : formatted.toString();
    }

    public static String redactArgument(String argument) {
        if (argument == null) {
            return "null";
        }

        String normalized = argument.toLowerCase(Locale.ROOT);
        for (String marker : SENSITIVE_MARKERS) {
            if (normalized.contains(marker)) {
                // Keep a -D property name to help diagnose configuration, but never its value.
                int separator = argument.indexOf('=');
                if (normalized.startsWith("-d") && separator > 2) {
                    return argument.substring(0, separator) + "=<redacted>";
                }
                return "<redacted>";
            }
        }
        return argument;
    }
}
