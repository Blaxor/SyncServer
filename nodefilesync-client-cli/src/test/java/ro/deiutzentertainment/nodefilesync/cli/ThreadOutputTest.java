package ro.deiutzentertainment.nodefilesync.cli;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class ThreadOutputTest {

    @AfterEach
    void restore() {
        ThreadOutput.uninstall();
    }

    @Test
    void d5_145_aCapturedCommandReturnsWhatItPrintedAndItsExitCode() {
        ThreadOutput.install();

        ThreadOutput.Captured captured = ThreadOutput.capture(() -> {
            System.out.println("to out");
            System.err.println("to err");
            return 3;
        });

        assertEquals(3, captured.exitCode());
        assertEquals("to out" + System.lineSeparator(), captured.stdout());
        assertEquals("to err" + System.lineSeparator(), captured.stderr());
    }

    @Test
    void d5_146_anotherThreadKeepsPrintingToTheRealStream() throws Exception {
        PrintStream before = System.out;
        ByteArrayOutputStream real = new ByteArrayOutputStream();
        System.setOut(new PrintStream(real, true));
        try {
            ThreadOutput.install();
            CountDownLatch inside = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            ThreadOutput.Captured[] result = new ThreadOutput.Captured[1];
            Thread captor = new Thread(() -> result[0] = ThreadOutput.capture(() -> {
                System.out.println("captured line");
                inside.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return 0;
            }));
            captor.start();
            inside.await();

            System.out.println("agent line");
            release.countDown();
            captor.join();

            assertEquals("agent line" + System.lineSeparator(), real.toString());
            assertEquals("captured line" + System.lineSeparator(), result[0].stdout());
        } finally {
            ThreadOutput.uninstall();
            System.setOut(before);
        }
    }

    @Test
    void d5_147_uninstallPutsTheOriginalStreamsBack() {
        PrintStream original = System.out;

        ThreadOutput.install();
        ThreadOutput.uninstall();

        assertSame(original, System.out);
    }
}
