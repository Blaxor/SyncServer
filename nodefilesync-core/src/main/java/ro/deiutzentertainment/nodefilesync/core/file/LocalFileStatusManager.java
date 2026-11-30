package ro.deiutzentertainment.nodefilesync.core.file;

import ro.deiutzentertainment.nodefilesync.core.datastorage.ApplicationDataHelper;
import ro.deiutzentertainment.nodefilesync.core.datastorage.model.LocalDataModel;
import ro.deiutzentertainment.nodefilesync.proto.ELocalStatus;
import ro.deiutzentertainment.nodefilesync.proto.TLocalStatus;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class LocalFileStatusManager {

    private final HashMap<TMetadata, TLocalStatus> localDataMap = new HashMap<>();
    private static LocalFileStatusManager instance;

    private LocalFileStatusManager() {
        buildLocalCache();
    }

    public static LocalFileStatusManager getInstance() {
        if (instance == null) {
            instance = new LocalFileStatusManager();
        }
        return instance;
    }


    private void buildLocalCache() {
        LocalDataModel localData = ApplicationDataHelper.getInstance().getLocalData();
        if (localData.getData() == null)
            return;
        localData.getData().forEach(tLocalStatus -> {
            localDataMap.put(tLocalStatus.getMetadata(), tLocalStatus);
        });
    }

    public void updateStatus(TMetadata metadata, ELocalStatus status) {
        synchronized (localDataMap) {
            TLocalStatus.Builder builder = TLocalStatus.newBuilder();
            if (localDataMap.containsKey(metadata)) {
                builder.mergeFrom(localDataMap.get(metadata));
            }
            builder.setLastKnownStatus(status);
            TLocalStatus current = builder.build();

            localDataMap.put(metadata, current);
        }


    }

    public void updatePath(TMetadata metadata, String path) {
        synchronized (localDataMap) {
            TLocalStatus.Builder builder = TLocalStatus.newBuilder();
            if (localDataMap.containsKey(metadata)) {
                builder.mergeFrom(localDataMap.get(metadata));
            }
            builder.setPath(path);
            TLocalStatus current = builder.build();

            localDataMap.put(metadata, current);
        }
    }

    public void save() {
        List<TLocalStatus> data = new ArrayList<>();
        synchronized (localDataMap) {
            localDataMap.forEach((metadata, tLocalStatus) -> {
                data.add(tLocalStatus);
            });
        }
        ApplicationDataHelper.getInstance().updateLocalData(new LocalDataModel(data));

    }
}
