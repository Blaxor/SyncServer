package ro.deiutzentertainment.nodefilesync.core.folder;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * A registered synced folder: id, display name, local path, per-device excludes, enabled state
 * and send delay.
 *
 * <p>{@code excludes} must already be normalized ({@link ExcludePatternNormalizer}); the excludes
 * are per-device state and are never synced to other devices.
 */
public record FolderRecord(
        String id,
        String name,
        Path localPath,
        List<String> excludes,
        boolean enabled,
        Duration sendDelay) {

    public static final Duration DEFAULT_SEND_DELAY = Duration.ofSeconds(5);

    public FolderRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(localPath, "localPath");
        Objects.requireNonNull(sendDelay, "sendDelay");
        if (id.isBlank()) {
            throw new IllegalArgumentException("Folder id must not be blank");
        }
        if (name.isBlank()) {
            throw new IllegalArgumentException("Folder name must not be blank");
        }
        excludes = excludes == null ? List.of() : List.copyOf(excludes);
        localPath = localPath.toAbsolutePath().normalize();
    }

    public FolderRecord withExcludes(List<String> newExcludes) {
        return new FolderRecord(id, name, localPath, newExcludes, enabled, sendDelay);
    }

    public FolderRecord withEnabled(boolean newEnabled) {
        return new FolderRecord(id, name, localPath, excludes, newEnabled, sendDelay);
    }

    public FolderRecord withSendDelay(Duration newSendDelay) {
        return new FolderRecord(id, name, localPath, excludes, enabled, newSendDelay);
    }
}
