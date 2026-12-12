package ro.deiutzentertainment.nodefilesync.cli;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.function.IntSupplier;

/**
 * Lets the agent run a command that prints to {@code System.out} and {@code System.err} and collect what that
 * thread printed, while every other thread keeps printing to the real streams.
 */
public final class ThreadOutput {

    /** What a captured command printed and returned. */
    public record Captured(int exitCode, String stdout, String stderr) {
    }

    private static final ThreadLocal<ByteArrayOutputStream> OUT = new ThreadLocal<>();
    private static final ThreadLocal<ByteArrayOutputStream> ERR = new ThreadLocal<>();

    private static PrintStream originalOut;
    private static PrintStream originalErr;
    private static PrintStream routedOut;
    private static PrintStream routedErr;

    private ThreadOutput() {
    }

    /** Replaces {@code System.out} and {@code System.err} with streams that {@link #capture} can redirect. */
    public static synchronized void install() {
        if (routedOut != null) {
            return;
        }
        originalOut = System.out;
        originalErr = System.err;
        routedOut = routed(originalOut, OUT);
        routedErr = routed(originalErr, ERR);
        System.setOut(routedOut);
        System.setErr(routedErr);
    }

    /** Puts back the streams that were replaced by {@link #install}. */
    public static synchronized void uninstall() {
        if (routedOut == null) {
            return;
        }
        if (System.out == routedOut) {
            System.setOut(originalOut);
        }
        if (System.err == routedErr) {
            System.setErr(originalErr);
        }
        routedOut = null;
        routedErr = null;
    }

    /** Runs the command on this thread and returns its exit code with what it printed; needs {@link #install}. */
    public static Captured capture(IntSupplier command) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        OUT.set(out);
        ERR.set(err);
        try {
            int code = command.getAsInt();
            return new Captured(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
        } finally {
            OUT.remove();
            ERR.remove();
        }
    }

    private static PrintStream routed(PrintStream fallback, ThreadLocal<ByteArrayOutputStream> local) {
        OutputStream target = new OutputStream() {
            private OutputStream current() {
                ByteArrayOutputStream captured = local.get();
                return captured != null ? captured : fallback;
            }

            @Override
            public void write(int b) throws java.io.IOException {
                current().write(b);
            }

            @Override
            public void write(byte[] b, int off, int len) throws java.io.IOException {
                current().write(b, off, len);
            }

            @Override
            public void flush() throws java.io.IOException {
                current().flush();
            }
        };
        return new PrintStream(target, true, StandardCharsets.UTF_8);
    }
}
