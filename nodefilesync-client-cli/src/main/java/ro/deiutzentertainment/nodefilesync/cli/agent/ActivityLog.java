package ro.deiutzentertainment.nodefilesync.cli.agent;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * The device's activity log: one line per event, newest last, in a file in the state folder. The file is
 * replaced by a new one when it would pass the size limit; the older files are kept as {@code .1}, {@code .2}
 * and so on, and the oldest is deleted, so the log never grows past the limit times the number of files.
 */
public final class ActivityLog {

    public static final String FILE_NAME = "agent.log";
    public static final String INFO = "info";
    public static final String ERROR = "error";

    /** The size at which the log file is replaced. */
    public static final long DEFAULT_MAX_BYTES = 1024 * 1024;

    /** How many files are kept, the current one included. */
    public static final int DEFAULT_FILES = 5;

    private static final Map<Path, ActivityLog> OPEN = new ConcurrentHashMap<>();

    private final Path file;
    private final long maxBytes;
    private final int files;
    private final Clock clock;

    public ActivityLog(Path file, long maxBytes, int files, Clock clock) {
        this.file = file;
        this.maxBytes = maxBytes;
        this.files = Math.max(1, files);
        this.clock = clock;
    }

    /** The log of the state folder; one object per folder, so the writers of one process share it. */
    public static ActivityLog forState(Path stateRoot) {
        return OPEN.computeIfAbsent(stateRoot.toAbsolutePath().normalize(),
                root -> new ActivityLog(root.resolve(FILE_NAME), DEFAULT_MAX_BYTES, DEFAULT_FILES, Clock.systemUTC()));
    }

    /** Adds one line; the text keeps to one line. Failing to write never stops the caller. */
    public synchronized void write(String level, String text) {
        String line = Instant.now(clock) + " " + level + " " + text.replace('\r', ' ').replace('\n', ' ') + "\n";
        byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            if (Files.exists(file) && Files.size(file) + bytes.length > maxBytes) {
                rotate();
            }
            Files.write(file, bytes, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            // The log is a convenience; a full disk must not stop the sync.
        }
    }

    private void rotate() throws IOException {
        Files.deleteIfExists(numbered(files - 1));
        for (int i = files - 2; i >= 1; i--) {
            if (Files.exists(numbered(i))) {
                Files.move(numbered(i), numbered(i + 1));
            }
        }
        if (files > 1) {
            Files.move(file, numbered(1));
        } else {
            Files.delete(file);
        }
    }

    private Path numbered(int n) {
        return file.resolveSibling(file.getFileName() + "." + n);
    }

    /** The last lines, oldest first, over the current file and the rotated ones. */
    public synchronized List<String> tail(int count) {
        return tail(count, null);
    }

    /** The last lines of the given level, oldest first. */
    public synchronized List<String> recent(String level, int count) {
        return tail(count, level);
    }

    private List<String> tail(int count, String level) {
        List<String> found = new ArrayList<>();
        for (int i = 0; i < files && found.size() < count; i++) {
            Path part = i == 0 ? file : numbered(i);
            if (!Files.exists(part)) {
                continue;
            }
            List<String> lines;
            try {
                lines = Files.readAllLines(part, StandardCharsets.UTF_8);
            } catch (IOException e) {
                continue;
            }
            for (int j = lines.size() - 1; j >= 0 && found.size() < count; j--) {
                String line = lines.get(j);
                if (level == null || line.startsWith(level + " ", line.indexOf(' ') + 1)) {
                    found.add(line);
                }
            }
        }
        java.util.Collections.reverse(found);
        return found;
    }

    /** A stream that prints to the console and adds each line it prints to this log at the given level. */
    public PrintStream tee(PrintStream console, String level) {
        return new PrintStream(new LineTee(console, line -> write(level, line)), true, StandardCharsets.UTF_8);
    }

    /** Passes bytes through at once and reports each finished line. */
    private static final class LineTee extends OutputStream {
        private final OutputStream through;
        private final Consumer<String> lines;
        private final ByteArrayOutputStream pending = new ByteArrayOutputStream();

        LineTee(OutputStream through, Consumer<String> lines) {
            this.through = through;
            this.lines = lines;
        }

        @Override
        public synchronized void write(int b) throws IOException {
            through.write(b);
            if (b == '\n') {
                emit();
            } else {
                pending.write(b);
            }
        }

        @Override
        public synchronized void write(byte[] b, int off, int len) throws IOException {
            through.write(b, off, len);
            for (int i = off; i < off + len; i++) {
                if (b[i] == '\n') {
                    emit();
                } else {
                    pending.write(b[i]);
                }
            }
        }

        private void emit() {
            String line = pending.toString(StandardCharsets.UTF_8);
            pending.reset();
            if (!line.isBlank()) {
                lines.accept(line.stripTrailing());
            }
        }

        @Override
        public void flush() throws IOException {
            through.flush();
        }
    }
}
