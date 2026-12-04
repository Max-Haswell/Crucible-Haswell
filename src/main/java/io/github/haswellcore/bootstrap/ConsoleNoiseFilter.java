package io.github.haswellcore.bootstrap;

/**
 * Drops a small, exact set of known-benign upstream log lines from the console.
 *
 * <p>Two of the messages this filter knows about have a primary, behavioural fix in the core,
 * so in a healthy boot their needles never match anything; the third has no safe primary fix and
 * is suppressed here directly:</p>
 *
 * <ul>
 *   <li>Hodgepodge's "Thermos/Bukkit detected" banner - {@code HodgepodgeBukkitProbeTransformer}
 *       rewrites the false-alarm Bukkit probe in {@code HodgepodgeCore}'s constructor to a
 *       constant {@code null}, so the banner code can never execute (HANDOFF Issue 4).</li>
 *   <li>UniMixins' "MixinBootstrap.doInit() called during a tweak constructor!" ERROR -
 *       {@code HaswellCoreRfbPlugin.nameLaunchThreadMain()} names the launch thread {@code main},
 *       which is exactly what RFB's line-number hack (Launch.java:31-35) and the UniMixins
 *       heuristic are designed for; the ERROR no longer fires and the mixin phase stays
 *       {@code PREINIT} (HANDOFF Issue 1).</li>
 *   <li>GTNHLib's "Unable to find team for player &lt;uuid&gt; (&lt;name&gt;)" ERROR -
 *       {@code TeamManager.getTeamByPlayer} logs ERROR on the contractually-valid null path that
 *       {@code getOrCreateTeam} takes on a player's first login, then creates the team anyway;
 *       login succeeds and no data is lost (HANDOFF Issue 2). This is a third-party mod's own
 *       logging bug - there is no HaswellCore-side behavioural fix short of transforming a class
 *       inside GTNHLib's RFB classloader, which would be brittle across GTNHLib releases - so the
 *       console layer is the suppression point. Unlike the two above, this needle is expected to
 *       match on every fresh-server first login; that is correct, not a regression.</li>
 * </ul>
 *
 * <p>For the first two, this filter stays as the safety net for the cases where a primary fix
 * cannot engage: a future Hodgepodge release restructuring the probe pattern, or an exotic
 * launcher path that renames/retreads the thread after plugin construction. All three messages
 * originally fired on every (first) boot even though everything was configured correctly, and
 * none of the three components offers a way to silence them, which is why this filter exists.</p>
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
            // GTNHLib TeamManager.getTeamByPlayer(): logs ERROR on the contractually-valid
            // null path that getOrCreateTeam takes on a player's first login, then creates
            // the team anyway (HANDOFF Issue 2). No safe primary fix exists (it would mean
            // transforming a class inside GTNHLib's RFB classloader), so this is the
            // suppression point. Expected to match on every fresh-server first login.
            "Unable to find team for player",
    };

    /**
     * A banner separator is a line of nothing but {@code =} characters, optionally behind
     * {@code [HH:mm:ss] [LEVEL]} prefix groups (with ANSI colour codes inside them). The
     * length floor keeps short decorative {@code ====} from unrelated output untouched;
     * Hodgepodge's own separators are 98 characters wide.
     */
    private static final int MIN_SEPARATOR_LENGTH = 40;

    /**
     * @return {@code true} when the decoded console line is known-benign upstream noise.
     */
    static boolean isSuppressed(String line) {
        if (line == null || line.isEmpty()) {
            return false;
        }
        // Never suppress HaswellCore's own diagnostics: they carry the "[HaswellCore]" tag and
        // may quote upstream messages by design. (v66 bug: the transformer's one-line proof
        // that the Bukkit probe was neutralized quoted the trigger phrase and got eaten here;
        // the message was reworded and this exemption added as the systemic guard.)
        if (line.contains("[HaswellCore]")) {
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