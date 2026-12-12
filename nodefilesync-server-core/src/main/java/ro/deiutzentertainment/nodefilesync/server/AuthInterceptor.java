package ro.deiutzentertainment.nodefilesync.server;

import com.google.protobuf.Descriptors;
import com.google.protobuf.Message;
import io.grpc.ForwardingServerCallListener;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TRequestHeader;

/**
 * Checks the device credentials in the {@code header} field of every request message, streamed
 * ones included, and closes the call as UNAUTHENTICATED when they are not valid. Only
 * {@code Enroll} runs without credentials. A removed device is told why; any other refusal
 * gets {@link #GENERIC_REFUSAL}.
 */
public final class AuthInterceptor implements ServerInterceptor {

    public static final String GENERIC_REFUSAL = "authentication failed";

    private static final String ENROLL = SyncServiceGrpc.getEnrollMethod().getFullMethodName();

    private final DeviceRegistry registry;

    public AuthInterceptor(DeviceRegistry registry) {
        this.registry = registry;
    }

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(ServerCall<ReqT, RespT> call, Metadata headers,
                                                                 ServerCallHandler<ReqT, RespT> next) {
        if (ENROLL.equals(call.getMethodDescriptor().getFullMethodName())) {
            return next.startCall(call, headers);
        }
        return new ForwardingServerCallListener.SimpleForwardingServerCallListener<>(next.startCall(call, headers)) {
            private boolean refused;

            @Override
            public void onMessage(ReqT message) {
                if (refused) {
                    return;
                }
                String problem = check(message);
                if (problem != null) {
                    refused = true;
                    call.close(Status.UNAUTHENTICATED.withDescription(problem), new Metadata());
                    return;
                }
                super.onMessage(message);
            }

            @Override
            public void onHalfClose() {
                if (!refused) {
                    super.onHalfClose();
                }
            }
        };
    }

    /** Null if the message carries valid credentials, otherwise the refusal to send back. */
    private String check(Object message) {
        TRequestHeader header = header(message);
        if (header == null) {
            return GENERIC_REFUSAL;
        }
        DeviceRegistry.AuthResult result = registry.authenticate(header.getDeviceId(), header.getDeviceSecret(),
                header.getDeviceTimeMillis());
        return switch (result.outcome()) {
            case OK -> null;
            case REMOVED -> result.reason();
            case UNKNOWN -> GENERIC_REFUSAL;
        };
    }

    private static TRequestHeader header(Object message) {
        if (!(message instanceof Message m)) {
            return null;
        }
        Descriptors.FieldDescriptor field = m.getDescriptorForType().findFieldByName("header");
        if (field == null || !m.hasField(field) || !(m.getField(field) instanceof TRequestHeader h)) {
            return null;
        }
        return h;
    }
}
