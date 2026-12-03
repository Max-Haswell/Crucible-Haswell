package io.github.haswellcore.util;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Localization support for HaswellCore console output and configuration comments.
 *
 * <p>Two catalogs live under {@code assets/haswellcore/lang/} inside the server jar:
 * {@code ru_RU.properties} / {@code en_US.properties} (console line rules) and
 * {@code comments.properties} (English -> Russian descriptions for HaswellCore.yml
 * parameters). Every catalog can be overridden or extended from the directory
 * {@code haswellcore-lang/} next to the server jar (or {@code -Dhaswellcore.console.langdir=...}),
 * so an admin can fix a translation without rebuilding the jar.</p>
 *
 * <p>The active language is {@code -Dhaswellcore.language=ru|en} (or the same key in
 * {@code inject.properties}; the pre-rename {@code haswell.language} key is still
 * honoured); when unset the console and the config comments stay
 * English - Russian is an explicit opt-in, never inherited from the JVM locale.
 * Console rules only rewrite messages they recognise, everything else passes
 * through byte-for-byte.</p>
 */
public final class HaswellCoreLang {

    private static final String LANGUAGE_PROPERTY = "haswellcore.language";
    private static final String LANG_DIR_PROPERTY = "haswellcore.console.langdir";
    private static final String DEFAULT_LANG_DIR = "haswellcore-lang";
    private static final String RESOURCE_DIR = "/assets/haswellcore/lang/";

    /** One console line rule: a regex against the message plus a localized template. */
    public static final class Rule {
        private final Pattern pattern;
        private final String template;

        Rule(Pattern pattern, String template) {
            this.pattern = pattern;
            this.template = template;
        }

        String apply(String message) {
            Matcher matcher = pattern.matcher(message);
            if (!matcher.matches()) {
                return null;
            }
            String result = template;
            for (int i = 1; i <= matcher.groupCount(); i++) {
                String group = matcher.group(i);
                result = result.replace("{" + (i - 1) + "}", group == null ? "" : group);
            }
            return result;
        }
    }

    /**
     * The "[fully.qualified.Class:method:42]: " prefix FML's TracingPrintStream (and any
     * stdout capture built like it) decorates captured lines with. Note the closing
     * bracket comes before the colon - {@code [Class:method:42]: } - matching it in the
     * other order would silently never strip anything.
     */
    private static final Pattern SOURCE_DECORATION = Pattern.compile("^\\[[^\\]]*:[^\\]]*:\\d+\\]:\\s*");

    /**
     * The head of a short console line: {@code "[HH:mm:ss] [LEVEL] "} with no colon before
     * the message. The level token may be wrapped in ANSI colour codes, and log4j2's
     * {@code %highlight} emits MORE THAN ONE escape around it (a reset plus the style
     * sequence, e.g. {@code ESC[39m ESC[1;32mINFO ESC[39m}), so both sides allow any
     * number of escapes, not just one. Tolerating a single escape was the v19 regression:
     * every coloured log4j2 line missed the head split, fell through to the legacy
     * {@code "]: "} search, found nothing and passed through untranslated.
     * Bootstrap lines like {@code "[HaswellCore] ..."} deliberately do NOT match: they carry
     * a single bracket group and must keep reaching the rules whole.
     */
    private static final Pattern SHORT_FORMAT_HEAD = Pattern.compile(
        "^\\[[^\\]]*\\] \\[(?:\\u001B\\[[0-9;]*[A-Za-z])*[A-Z]+(?:\\u001B\\[[0-9;]*[A-Za-z])*\\] ");

    private static final Map<String, List<Rule>> RULES_BY_LANGUAGE = new LinkedHashMap<String, List<Rule>>();
    private static final Map<String, String> COMMENTS_RU = new LinkedHashMap<String, String>();
    private static boolean loaded = false;

    private HaswellCoreLang() {
    }

    /** {@code "ru"} or {@code "en"}; never null. */
    public static String language() {
        String configured = System.getProperty(LANGUAGE_PROPERTY);
        if (configured == null) {
            // Pre-rename key: releases up to Haswell v17 used haswell.language.
            configured = System.getProperty("haswell.language");
        }
        if (configured != null && !configured.trim().isEmpty()) {
            String normalized = configured.trim().toLowerCase(Locale.ROOT);
            return normalized.startsWith("ru") ? "ru" : "en";
        }
        // Deliberately no JVM-locale fallback: on a Russian Windows desktop the JVM default
        // locale is ru, which would translate the console and the config comments without the
        // admin ever asking for it. Russian is an explicit opt-in only.
        return "en";
    }

    /**
     * Picks between a localized pair for config VALUES and player-facing messages (unlike
     * comments, which go through comments.properties): Russian when {@code haswellcore.language=ru}
     * was explicitly requested, English otherwise - including when the property is unset or
     * {@code =en}. Only the default written into a freshly generated config uses this; an
     * existing config file always keeps whatever value the admin has in it.
     */
    public static String pick(String english, String russian) {
        return "ru".equals(language()) ? russian : english;
    }

    /**
     * Translates one rendered console line. Only the message part (after the short console
     * head {@code "[HH:mm:ss] [LEVEL] "}, or after the legacy {@code "]: "} one) is matched
     * against the rules; unrecognized lines are returned unchanged, minus the
     * {@code [Class:method:line]:} decoration.
     */
    public static String translateConsoleLine(String line) {
        ensureLoaded();
        List<Rule> rules = RULES_BY_LANGUAGE.get(language());
        if (rules == null || rules.isEmpty()) {
            return line;
        }
        String head;
        String message;
        Matcher shortHead = SHORT_FORMAT_HEAD.matcher(line);
        if (shortHead.lookingAt()) {
            // "[HH:mm:ss] [LEVEL] message" - the level possibly wrapped in ANSI colours.
            head = line.substring(0, shortHead.end());
            message = line.substring(shortHead.end());
        } else {
            // Legacy full format "[HH:mm:ss] [thread/LEVEL] [logger]: message", e.g. from
            // anything still rendering the old pattern; "]: " is its first occurrence.
            int separator = line.indexOf("]: ");
            head = separator >= 0 ? line.substring(0, separator + 3) : "";
            message = separator >= 0 ? line.substring(separator + 3) : line;
        }
        message = stripSourceDecoration(message);
        for (Rule rule : rules) {
            String translated = rule.apply(message);
            if (translated != null) {
                return head + translated;
            }
        }
        // Unrecognised lines keep their text but still lose the decoration: the
        // console is meant to read as a clean message feed, the file keeps the detail.
        return head + message;
    }

    private static String stripSourceDecoration(String message) {
        return SOURCE_DECORATION.matcher(message).replaceFirst("");
    }

    /** Russian description for a configuration comment, or the English text itself. */
    public static String translateComment(String english) {
        ensureLoaded();
        if (!"ru".equals(language())) {
            return english;
        }
        String russian = COMMENTS_RU.get(english.trim());
        return russian != null ? russian : english;
    }

    private static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        String langDir = System.getProperty(LANG_DIR_PROPERTY);
        if (langDir == null) {
            langDir = System.getProperty("haswell.console.langdir"); // pre-rename key
        }
        if (langDir == null) {
            langDir = DEFAULT_LANG_DIR;
            if (new File("haswell-core-lang").isDirectory()) {
                langDir = "haswell-core-lang"; // pre-rename default folder
            }
        }
        File externalDir = new File(langDir);
        for (String language : new String[]{"en", "ru"}) {
            String file = "ru".equals(language) ? "ru_RU.properties" : "en_US.properties";
            Properties jar = loadJar(file);
            Properties external = loadExternal(externalDir, file);
            jar.putAll(external);
            List<Rule> rules = new ArrayList<Rule>();
            SortedSet<String> ids = new TreeSet<String>();
            for (Object key : jar.keySet()) {
                String name = String.valueOf(key);
                if (name.endsWith(".pattern")) {
                    ids.add(name.substring(0, name.length() - ".pattern".length()));
                }
            }
            for (String id : ids) {
                String pattern = jar.getProperty(id + ".pattern");
                String template = jar.getProperty(id + ".text");
                if (pattern == null || template == null) {
                    continue;
                }
                try {
                    rules.add(new Rule(Pattern.compile(pattern), template));
                } catch (Exception e) {
                    System.err.println("[HaswellCore] Ignoring malformed console localization rule '" + id + "': " + e.getMessage());
                }
            }
            RULES_BY_LANGUAGE.put(language, rules);
        }
        Properties comments = loadJar("comments.properties");
        comments.putAll(loadExternal(externalDir, "comments.properties"));
        SortedSet<String> ids = new TreeSet<String>();
        for (Object key : comments.keySet()) {
            String name = String.valueOf(key);
            if (name.endsWith(".src")) {
                ids.add(name.substring(0, name.length() - ".src".length()));
            }
        }
        for (String id : ids) {
            String source = comments.getProperty(id + ".src");
            String russian = comments.getProperty(id + ".ru");
            if (source != null && russian != null) {
                COMMENTS_RU.put(source.trim(), russian.trim());
            }
        }
    }

    private static Properties loadJar(String file) {
        Properties properties = new Properties();
        InputStream stream = HaswellCoreLang.class.getResourceAsStream(RESOURCE_DIR + file);
        if (stream == null) {
            return properties;
        }
        try {
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (IOException e) {
            System.err.println("[HaswellCore] Could not read bundled localization catalog '" + file + "': " + e.getMessage());
        } finally {
            closeQuietly(stream);
        }
        return properties;
    }

    private static Properties loadExternal(File dir, String file) {
        Properties properties = new Properties();
        File candidate = new File(dir, file);
        if (!candidate.isFile()) {
            return properties;
        }
        InputStream stream = null;
        try {
            stream = new java.io.FileInputStream(candidate);
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (IOException e) {
            System.err.println("[HaswellCore] Could not read external localization catalog '" + candidate + "': " + e.getMessage());
        } finally {
            closeQuietly(stream);
        }
        return properties;
    }

    private static void closeQuietly(InputStream stream) {
        try {
            if (stream != null) {
                stream.close();
            }
        } catch (IOException ignored) {
        }
    }
}