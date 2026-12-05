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
        for (int i = 0; i < arguments.size(); i++) {
            String argument = arguments.get(i);
            if (argument == null || argument.isEmpty()) {
                continue;
            }
            if (formatted.length() > 0) {
                formatted.append(' ');
            }
            formatted.append(redactArgument(argument));

            // Some launchers pass secrets as two tokens (for example, --password hunter2).
            // Redacting only the option leaves the following value exposed. Mask that value
            // too, unless it is itself another separated sensitive option; in that case the
            // next loop iteration will mask its value as well.
            if (isSeparatedSensitiveOption(argument) && i + 1 < arguments.size()
                    && !isSeparatedSensitiveOption(arguments.get(i + 1))) {
                String value = arguments.get(++i);
                if (value != null && !value.isEmpty()) {
                    formatted.append(' ');
                    formatted.append("<redacted>");
                }
            }
        }
        return formatted.length() == 0 ? "(none)" : formatted.toString();
    }

    public static String redactArgument(String argument) {
        if (argument == null) {
            return "null";
        }

        String normalized = argument.toLowerCase(Locale.ROOT);
        if (containsSensitiveMarker(normalized)) {
            // Keep a -D property name to help diagnose configuration, but never its value.
            int separator = argument.indexOf('=');
            if (normalized.startsWith("-d") && separator > 2) {
                return argument.substring(0, separator) + "=<redacted>";
            }
            return "<redacted>";
        }
        return argument;
    }

    private static boolean isSeparatedSensitiveOption(String argument) {
        if (argument == null || argument.length() < 2 || argument.charAt(0) != '-'
                || argument.startsWith("-D") || argument.indexOf('=') >= 0 || argument.indexOf(':') >= 0) {
            return false;
        }
        return containsSensitiveMarker(argument.toLowerCase(Locale.ROOT));
    }

    private static boolean containsSensitiveMarker(String normalized) {
        for (String marker : SENSITIVE_MARKERS) {
            if (normalized.contains(marker)) {
                return true;
            }
        }
        return false;
    }
}
