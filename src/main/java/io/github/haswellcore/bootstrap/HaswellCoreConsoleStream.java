package io.github.haswellcore.bootstrap;

import io.github.haswellcore.util.HaswellCoreLang;

import java.io.PrintStream;
import java.nio.charset.Charset;

/**
 * {@link PrintStream} that translates completed console lines through
 * {@link HaswellCoreLang} before they reach the real stream.
 *
 * <p>Installed by the bootstrap before log4j2 configures its console appenders, so
 * every log line (FML, Forge, Bukkit, HaswellCore bootstrap) flows through it. Bytes are
 * buffered until a newline, decoded with the stream's own charset, translated and
 * re-encoded - which keeps the console code page handling of Java 8 intact and makes
 * the pass-through case (unknown line, or {@code haswellcore.language=en} with identity
 * rules) byte-identical to the original output.</p>
 */
public class HaswellCoreConsoleStream extends PrintStream {

    private final byte[] pending = new byte[8192];
    private int pendingLength = 0;
    private final Charset charset;

    public HaswellCoreConsoleStream(PrintStream base, String encodingProperty) {
        // No-encoding PrintStream: bytes pass through untouched, which is exactly what a
        // translating wrapper wants - the charset field below drives our own decode/encode
        // of whole lines. (PrintStream(OutputStream, boolean, String) throws the checked
        // UnsupportedEncodingException, and the Charset overload only exists on Java 10+,
        // while this class is loaded by the Java 8 bootstrap.)
        super(base, true);
        this.charset = Charset.forName(resolveCharset(encodingProperty));
    }

    /** Replaces {@code System.out}/{@code System.err}; never throws, never leaves a half-installed state. */
    public static void install() {
        try {
            System.setOut(new HaswellCoreConsoleStream(System.out, "sun.stdout.encoding"));
            System.setErr(new HaswellCoreConsoleStream(System.err, "sun.stderr.encoding"));
        } catch (Throwable t) {
            System.err.println("[HaswellCore] Console localization disabled: " + t);
        }
    }

    private static String resolveCharset(String property) {
        String name = System.getProperty(property);
        if (name == null || name.trim().isEmpty()) {
            name = System.getProperty("file.encoding", "UTF-8");
        }
        try {
            Charset.forName(name);
            return name;
        } catch (Exception e) {
            return "UTF-8";
        }
    }

    @Override
    public synchronized void write(int b) {
        if (pendingLength == pending.length) {
            flushPending();
        }
        pending[pendingLength++] = (byte) b;
        if (b == '\n') {
            flushPending();
        }
    }

    @Override
    public synchronized void write(byte[] buf, int off, int len) {
        for (int i = off; i < off + len; i++) {
            write(buf[i]);
        }
    }

    @Override
    public synchronized void flush() {
        flushPending();
        super.flush();
    }

    @Override
    public void close() {
        flush();
    }

    private void flushPending() {
        if (pendingLength == 0) {
            return;
        }
        String text = new String(pending, 0, pendingLength, charset);
        pendingLength = 0;
        String terminator = "";
        if (text.endsWith("\n")) {
            text = text.substring(0, text.length() - 1);
            terminator = "\n";
            if (text.endsWith("\r")) {
                text = text.substring(0, text.length() - 1);
                terminator = "\r\n";
            }
        }
        String translated;
        try {
            translated = HaswellCoreLang.translateConsoleLine(text);
        } catch (Throwable t) {
            translated = text;
        }
        byte[] bytes = (translated + terminator).getBytes(charset);
        super.write(bytes, 0, bytes.length);
        super.flush();
    }
}