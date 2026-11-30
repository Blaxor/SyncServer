package ro.deiutzentertainment.nodefilesync.core.network.peer;

import com.google.protobuf.ByteString;
import ro.deiutzblaxo.cloud.net.channel.data.objects.PacketData;
import ro.deiutzblaxo.cloud.net.channel.network.client.CloudClient;
import ro.deiutzblaxo.cloud.threads.interfaces.CallBack;
import ro.deiutzentertainment.generated.proto.*;
import ro.deiutzentertainment.nodefilesync.core.network.callbacks.ReadChunkCallBack;

import java.io.IOException;

public class Connection implements ConnectionInterface {

    private final CloudClient networkClient;

    public Connection(String hostname, int port) throws IOException {
        networkClient = new CloudClient(hostname,port);
        networkClient.start();
    }

    @Override
    public void readChunk(TRequestChunkData metadata, ReadChunkCallBack readChunkCallBack) {
        PacketData dataRequest = new PacketData(EOperationType.E_OPERATION_TYPE_READ_CHUNK.getNumber(),metadata.toByteArray());
        networkClient.getGateway().makeRequestWithCallBack(dataRequest, readChunkCallBack);

    }

    @Override
    public void writeChunk(TRequestChunkData metadata, byte[] data) {
        TResponseChunkData tResponseChunkData = TResponseChunkData.newBuilder().setMetadata(metadata).setData(ByteString.copyFrom(data)).build();

        PacketData dataResponse = new PacketData(EOperationType.E_OPERATION_TYPE_WRITE_CHUNK.getNumber(), tResponseChunkData.toByteArray());

        networkClient.getGateway().makeRequest(dataResponse);

    }
}
