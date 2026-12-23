package ro.deiutzentertainment.nodefilesync.core.folder;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

import ro.deiutzentertainment.nodefilesync.core.datastorage.AtomicFiles;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateFileException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A {@link FolderRegistry} backed by a single JSON file, so CLI invocations (separate JVMs) see
 * folders registered by an earlier invocation.
 *
 * <p>This is a stop-gap: the protobuf state files ({@code targets.pb} etc., see
 * {@link ro.deiutzentertainment.nodefilesync.core.datastorage.ApplicationDataHelper}) do not yet
 * have a message for the new {@link FolderRecord} model, and wiring the folder registry into that
 * store is not done yet. Swap this out once that lands.
 * Writes replace the file atomically but are not lock-guarded the way the protobuf store is;
 * fine for the single-command, non-concurrent CLI use this currently serves.
 */
public final class JsonFileFolderRegistry implements FolderRegistry {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type RECORD_LIST_TYPE = new TypeToken<List<StoredRecord>>() {
    }.getType();

    private final Path storeFile;

    public JsonFileFolderRegistry(Path storeFile) {
        this.storeFile = storeFile;
    }

    @Override
    public List<FolderRecord> findAll() {
        return new ArrayList<>(load().values());
    }

    @Override
    public Optional<FolderRecord> findById(String id) {
        return Optional.ofNullable(load().get(id));
    }

    @Override
    public FolderRecord add(FolderRecord folder) throws FolderPathConflictException {
        Map<String, FolderRecord> all = load();
        FolderPathValidator.checkNoConflict(folder.localPath(), all.values());
        try {
            Files.createDirectories(folder.localPath());
            FolderMarkerFile.write(folder.localPath(), folder.id());
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write marker file for folder " + folder.id(), e);
        }
        all.put(folder.id(), folder);
        save(all);
        return folder;
    }

    @Override
    public void update(FolderRecord folder) {
        Map<String, FolderRecord> all = load();
        all.put(folder.id(), folder);
        save(all);
    }

    @Override
    public void remove(String id) {
        Map<String, FolderRecord> all = load();
        all.remove(id);
        save(all);
    }

    private Map<String, FolderRecord> load() {
        Map<String, FolderRecord> result = new LinkedHashMap<>();
        if (!Files.exists(storeFile)) {
            return result;
        }
        try {
            String json = Files.readString(storeFile, StandardCharsets.UTF_8);
            if (json.isBlank()) {
                return result;
            }
            List<StoredRecord> stored = GSON.fromJson(json, RECORD_LIST_TYPE);
            if (stored != null) {
                for (StoredRecord r : stored) {
                    result.put(r.id, r.toFolderRecord(storeFile));
                }
            }
            return result;
        } catch (IOException e) {
            throw StateFileException.unreadable("Could not read folder registry at " + storeFile, e);
        } catch (JsonParseException e) {
            throw StateFileException.unreadable("Could not read folder registry at " + storeFile, new IOException(e));
        }
    }

    private void save(Map<String, FolderRecord> all) {
        List<StoredRecord> stored = new ArrayList<>();
        for (FolderRecord r : all.values()) {
            stored.add(StoredRecord.from(r));
        }
        try {
            // the atomic replace would silently overwrite a read-only registry file, so refuse it here
            if (Files.exists(storeFile) && !Files.isWritable(storeFile)) {
                throw new AccessDeniedException(storeFile.toString(), null, "the registry file is read-only");
            }
            AtomicFiles.writeAtomic(storeFile, GSON.toJson(stored, RECORD_LIST_TYPE).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw StateFileException.notWritable("Could not write folder registry at " + storeFile, e);
        }
    }

    /** Plain JSON-friendly mirror of {@link FolderRecord} (records with a {@link Path} don't round-trip cleanly via Gson). */
    private static final class StoredRecord {
        String id;
        String name;
        String localPath;
        List<String> excludes;
        Boolean enabled;
        Long sendDelaySeconds;

        static StoredRecord from(FolderRecord r) {
            StoredRecord s = new StoredRecord();
            s.id = r.id();
            s.name = r.name();
            s.localPath = r.localPath().toString();
            s.excludes = r.excludes();
            s.enabled = r.enabled();
            s.sendDelaySeconds = r.sendDelay().toSeconds();
            return s;
        }

        FolderRecord toFolderRecord(Path storeFile) {
            requirePresent(id, "id", storeFile);
            requirePresent(name, "name", storeFile);
            requirePresent(localPath, "path", storeFile);
            return new FolderRecord(id, name, Path.of(localPath), excludes, enabled == null || enabled,
                    sendDelaySeconds == null ? FolderRecord.DEFAULT_SEND_DELAY : Duration.ofSeconds(sendDelaySeconds));
        }

        private static void requirePresent(String value, String field, Path storeFile) {
            if (value == null || value.isBlank()) {
                String problem = "A folder entry in " + storeFile + " is missing its " + field;
                throw StateFileException.unreadable(problem, new IOException(problem));
            }
        }
    }
}
