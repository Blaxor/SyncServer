package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.Channel;
import ro.deiutzentertainment.nodefilesync.cli.ClientClock;
import ro.deiutzentertainment.nodefilesync.core.ProtocolVersion;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TListFoldersRequest;
import ro.deiutzentertainment.nodefilesync.proto.TListFoldersResponse;
import ro.deiutzentertainment.nodefilesync.proto.TRequestHeader;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** Asks the server which shares this device can see, and how far this device's clock is off. */
public final class ServerShares {

    /** A share as the server lists it. */
    public record Share(String id, String name, long size) {
    }

    /** The shares plus this device's clock offset from the server and the limit beyond which it is a warning. */
    public record Listing(List<Share> shares, long clockOffsetMillis, long clockWarningMillis) {
    }

    private static final int CALL_SECONDS = 30;

    private ServerShares() {
    }

    public static Listing list(Channel channel, TDeviceCredentials credentials) {
        TRequestHeader header = TRequestHeader.newBuilder().setDeviceId(credentials.getDeviceId())
                .setDeviceSecret(credentials.getDeviceSecret()).setDeviceTimeMillis(ClientClock.get().millis())
                .setProtocolVersion(ProtocolVersion.CURRENT).build();
        TListFoldersResponse r = SyncServiceGrpc.newBlockingStub(channel).withDeadlineAfter(CALL_SECONDS, TimeUnit.SECONDS)
                .listFolders(TListFoldersRequest.newBuilder().setHeader(header).build());
        List<Share> shares = r.getFoldersList().stream()
                .map(f -> new Share(f.getFolderId(), f.getName(), f.getSizeBytes())).toList();
        return new Listing(shares, r.getClockOffsetMillis(), r.getClockWarningMillis());
    }
}
