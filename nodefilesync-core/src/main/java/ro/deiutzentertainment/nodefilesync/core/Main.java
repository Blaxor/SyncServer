package ro.deiutzentertainment.nodefilesync.core;

import com.google.protobuf.ByteString;
import ro.deiutzentertainment.nodefilesync.core.file.LocalFileStatusManager;
import ro.deiutzentertainment.nodefilesync.core.objects.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.core.objects.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.core.objects.TMetadata;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class Main {

    public static void main(String[] args) throws IOException {
        LocalFileStatusManager localFileStatusManager = LocalFileStatusManager.getInstance();

        TMetadata tMetadata = getTestTMetadata();

        localFileStatusManager.updatePath(tMetadata, "this/is/my/path");
        localFileStatusManager.updateStatus(tMetadata, ELocalStatus.E_LOCAL_STATUS_SYNC_FAILURE);

        localFileStatusManager.save();
    }


    private static TMetadata getTestTMetadata() {
//        TMetadata tMetadata = new TMetadata("ID_Tmetadata", 1, "tteeetttee".getBytes(StandardCharsets.UTF_8),
//
//                new TFileMetadata("ID_TfileMetadata", "path/to/storage",
//                        );
//        "I_AM_THE_FILE.txt", "CheckSum".getBytes(StandardCharsets.UTF_8),new ArrayList<>()})


        List<TFileChunkMetadata> chunkList = new ArrayList<>();
        chunkList.add(new TFileChunkMetadata("Chunk_1","chunk-1-checksum".getBytes(StandardCharsets.UTF_8)));

        List<TFileMetadata> cc
    }
}
