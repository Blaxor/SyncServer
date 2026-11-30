package ro.deiutzentertainment.nodefilesync.core.network.peer;

import ro.deiutzentertainment.generated.proto.TFileChunkMetadata;
import ro.deiutzentertainment.generated.proto.TRequestChunkData;
import ro.deiutzentertainment.nodefilesync.core.network.callbacks.ReadChunkCallBack;

import java.io.IOException;

public interface ConnectionInterface {

    void readChunk(TRequestChunkData metadata, ReadChunkCallBack readChunkCallBack);

    void writeChunk(TRequestChunkData metadata, byte[] data);

}
