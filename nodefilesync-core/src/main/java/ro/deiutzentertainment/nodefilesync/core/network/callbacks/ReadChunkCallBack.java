package ro.deiutzentertainment.nodefilesync.core.network.callbacks;

import lombok.extern.slf4j.Slf4j;
import ro.deiutzblaxo.cloud.net.channel.data.objects.PacketData;
import ro.deiutzblaxo.cloud.threads.interfaces.CallBack;
import ro.deiutzentertainment.generated.proto.EOperationType;
import ro.deiutzentertainment.nodefilesync.core.network.exception.InvalidCallBackOperationNetworkException;

/**
 * Used for {@link ro.deiutzentertainment.generated.proto.EOperationType} of type READ_CHUNK
 */
@Slf4j
public class ReadChunkCallBack implements CallBack<PacketData> {

    private static final EOperationType expectedOperationType = EOperationType.E_OPERATION_TYPE_READ_CHUNK;

    @Override
    public void finished(PacketData value) {
        if(value.getHeader().getOperation() != expectedOperationType.getNumber())
            throw new InvalidCallBackOperationNetworkException("Operation " + value.getHeader().getOperation() + " is not valid for this callback, should be " + expectedOperationType);
        log.info("Here we did received the needed chunk." + value.getBody());

        //TODO IMPLEMENT THE FILE WRITER/MANAGER
    }
}
