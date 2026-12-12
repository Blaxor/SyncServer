package ro.deiutzentertainment.nodefilesync.core.manifest;

import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;

/**
 * Decides whether an entry is the version a deletion note records. A deletion removes only that
 * version: a file whose content differs is an edit and is kept.
 */
public final class DeletedVersion {

    private DeletedVersion() {
    }

    /** True when the entry has the note's kind and, for files, its bytes; for links, its target. */
    public static boolean matches(TFileMetadata entry, TFileMetadata note) {
        return entry.getEntryType() == note.getEntryType()
                && entry.getCheckSum().equals(note.getCheckSum())
                && entry.getSize() == note.getSize()
                && entry.getSymlinkTarget().equals(note.getSymlinkTarget());
    }
}
