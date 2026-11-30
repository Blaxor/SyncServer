package ro.deiutzentertainment.nodefilesync.core.folder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Minimal in-memory {@link FolderRegistry}, used as a stand-in until NFILESYNC-5's persistence
 * layer is available (see the interface's javadoc). Holds no state across process restarts.
 */
public final class InMemoryFolderRegistry implements FolderRegistry {

    private final Map<String, FolderRecord> byId = new ConcurrentHashMap<>();

    @Override
    public List<FolderRecord> findAll() {
        return new ArrayList<>(byId.values());
    }

    @Override
    public Optional<FolderRecord> findById(String id) {
        return Optional.ofNullable(byId.get(id));
    }

    @Override
    public FolderRecord add(FolderRecord folder) throws FolderPathConflictException {
        FolderPathValidator.checkNoConflict(folder.localPath(), byId.values());
        try {
            Files.createDirectories(folder.localPath());
            FolderMarkerFile.write(folder.localPath(), folder.id());
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write marker file for folder " + folder.id(), e);
        }
        byId.put(folder.id(), folder);
        return folder;
    }

    @Override
    public void update(FolderRecord folder) {
        byId.put(folder.id(), folder);
    }

    @Override
    public void remove(String id) {
        byId.remove(id);
    }
}
