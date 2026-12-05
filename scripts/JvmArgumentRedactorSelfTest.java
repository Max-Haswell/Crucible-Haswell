import io.github.haswellcore.util.JvmArgumentRedactor;

import java.util.Arrays;
import java.util.Collections;

/** Standalone regression test for crash-report JVM argument redaction, run against the built jar. */
public final class JvmArgumentRedactorSelfTest {
    private static int failures;

    public static void main(String[] args) {
        checkArgument("heap size retained", "-Xmx4G", "-Xmx4G");
        checkArgument("language retained", "-Dhaswellcore.language=ru", "-Dhaswellcore.language=ru");
        checkArgument("password value redacted", "-Ddatabase.password=hunter2", "-Ddatabase.password=<redacted>");
        checkArgument("token value redacted", "-Dtelemetry.endpoint=collector?token=abc123", "-Dtelemetry.endpoint=<redacted>");
        checkArgument("agent argument redacted", "-javaagent:agent.jar?auth=abc123", "<redacted>");
        checkArgument("marker matching ignores case", "-DAPI_TOKEN=abc123", "-DAPI_TOKEN=<redacted>");
        checkFormatted("formatted arguments", Arrays.asList("-Xmx4G", "-Ddb.password=secret", "-Dhaswellcore.language=ru"),
                "-Xmx4G -Ddb.password=<redacted> -Dhaswellcore.language=ru");
        checkFormatted("separated password value redacted", Arrays.asList("--password", "hunter2"),
                "<redacted> <redacted>");
        checkFormatted("separated API key value redacted", Arrays.asList("--api-key", "key-123"),
                "<redacted> <redacted>");
        checkFormatted("consecutive sensitive options do not leak", Arrays.asList("--password", "--token", "abc123"),
                "<redacted> <redacted> <redacted>");
        checkFormatted("inline value leaves following argument intact", Arrays.asList("--password=hunter2", "-Xmx4G"),
                "<redacted> -Xmx4G");
        checkFormatted("empty argument list", Collections.<String>emptyList(), "(none)");
        checkFormatted("null argument list", null, "(none)");

        if (failures > 0) {
            System.err.println("JvmArgumentRedactorSelfTest: " + failures + " failure(s)");
            System.exit(1);
        }
        System.out.println("JvmArgumentRedactorSelfTest: all 13 cases passed");
    }

    private static void checkArgument(String name, String input, String expected) {
        checkResult(name, JvmArgumentRedactor.redactArgument(input), expected);
    }

    private static void checkFormatted(String name, java.util.List<String> input, String expected) {
        checkResult(name, JvmArgumentRedactor.formatArguments(input), expected);
    }

    private static void checkResult(String name, String actual, String expected) {
        if (expected.equals(actual)) {
            System.out.println("PASS " + name);
        } else {
            failures++;
            System.err.println("FAIL " + name + ": expected '" + expected + "', got '" + actual + "'");
        }
    }
}
