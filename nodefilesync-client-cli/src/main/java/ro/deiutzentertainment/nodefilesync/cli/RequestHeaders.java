package ro.deiutzentertainment.nodefilesync.cli;

import ro.deiutzentertainment.nodefilesync.core.ProtocolVersion;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TRequestHeader;

import java.time.Clock;

/** Makes the header every call to the server carries. */
public final class RequestHeaders {

    private RequestHeaders() {
    }

    /** Identifies this device and tells the server its current time. */
    public static TRequestHeader of(TDeviceCredentials credentials, Clock clock) {
        return TRequestHeader.newBuilder().setDeviceId(credentials.getDeviceId())
                .setDeviceSecret(credentials.getDeviceSecret()).setDeviceTimeMillis(clock.millis())
                .setProtocolVersion(ProtocolVersion.CURRENT).build();
    }
}
