package io.github.haswellcore.bootstrap;

/**
 * Drops a small, exact set of known-benign upstream log lines from the console.
 *
 * <p>Two third-party messages fire on every boot of a HaswellCore server even though
 * everything is configured correctly, and neither component offers a way to silence
 * them (see docs/HANDOFF-upstream-issues.md, Issues 1 and 4):</p>
 *
 * <ul>
 *   <li>Hodgepodge's {@code HodgepodgeCore} constructor probes for {@code org.bukkit.World}
 *       and, finding it, logs a four-line "Thermos/Bukkit detected; This is an unsupported
 *       configuration" banner. HaswellCore <em>is</em> the Bukkit/Forge hybrid, so the probe
 *       can never come back empty - the warning is a guaranteed false alarm.</li>
 *   <li>UniMixins' {@code MixinServiceLaunchWrapper.init()} logs
 *       "MixinBootstrap.doInit() called during a tweak constructor!" because its
 *       {@code findInStackTrace} heuristic returns 0 for any thread not named {@code main}
 *       (RFB launches on {@code RFB-Main}), and {@code 0 < 4} trips the ERROR. Renaming the
 *       launch thread would flip the mixin startup phase instead, so the thread is left
 *       alone and only the message is dropped.</li>
 * </ul>
 *
 * <p>The filter runs in {@link HaswellCoreConsoleStream#flushPending()}, the single choke
 * point every console line passes through (log4j2 console appenders are configured with
 * {@code follow="true"}, so they resolve the current - wrapped - {@code System.out} on every
 * write, and the JUL fallback handler likewise prints through {@code System.out}). Matching
 * is deliberately narrow: exact substrings of the three message bodies, plus banner
 * separator lines (nothing but {@code =} behind the optional {@code [HH:mm:ss] [LEVEL]}
 * prefix). Suppression is console-only - the log4j2 file appenders still receive every
 * line, so {@code logs/latest.log} keeps the full diagnostics.</p>
 *
 * <p>If an upstream release rewords any of these messages, the needles simply stop
 * matching and the line reappears on the console; nothing else changes. Loaded during the
 * early bootstrap, so it must stay Java 8 compatible.</p>
 */
final class ConsoleNoiseFilter {

    private ConsoleNoiseFilter() {
    }

    /**
     * Exact substrings of the suppressed message bodies. Deliberately prefix-agnostic:
     * the log4j2 pattern ({@code [HH:mm:ss] [LEVEL] msg}) and any ANSI colouring around
     * the level token stay in front of the text and must not affect the match.
     */
    private static final String[] SUPPRESSED_SUBSTRINGS = {
            // Hodgepodge HodgepodgeCore ctor: the Bukkit probe warning (HANDOFF Issue 4).
            "Thermos/Bukkit detected",
            "for CraftServer Package",
            // UniMixins MixinServiceLaunchWrapper.init(): thread-name heuristic false
            // positive (HANDOFF Issue 1).
            "MixinBootstrap.doInit() called during a tweak constructor",
    };

    /**
     * A banner separator is a line of nothing but {@code =} characters, optionally behind
     * {@code [HH:mm:ss] [LEVEL]} prefix groups (with ANSI colour codes inside them). The
     * length floor keeps short decorative {@code ====} from unrelated output untouched;
     * Hodgepodge's own separators are 98 characters wide.
     */
    private static final int MIN_SEPARATOR_LENGTH = 40;

    /** @return {@code true} when the decoded console line is known-benign upstream noise. */
    static boolean isSuppressed(String line) {
        if (line == null || line.isEmpty()) {
            return false;
        }
        for (String needle : SUPPRESSED_SUBSTRINGS) {
            if (line.contains(needle)) {
                return true;
            }
        }
        return isBannerSeparator(line);
    }

    private static boolean isBannerSeparator(String line) {
        String s = line;
        // Peel leading "[...]" groups (timestamp, level token) until nothing bracketed is
        // left. ANSI escapes such as ESC [ 3 3 m contain no ']', so the first ']' always
        // closes the group the way the log4j2 pattern emits it.
        while (true) {
            s = s.trim();
            if (!s.startsWith("[")) {
                break;
            }
            int close = s.indexOf(']');
            if (close < 0) {
                break;
            }
            s = s.substring(close + 1);
        }
        s = s.trim();
        if (s.length() < MIN_SEPARATOR_LENGTH) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) != '=') {
                return false;
            }
        }
        return true;
    }
}