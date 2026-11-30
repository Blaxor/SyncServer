package ro.deiutzentertainment.nodefilesync.core.datastorage;

import lombok.Getter;

public enum DataFileType {

    LOCAL_FILE_PATHS("", "local_data.dat");

    @Getter
    private final String path, name;

    DataFileType(String path, String name) {
        this.path = path;
        this.name = name;
    }
}
