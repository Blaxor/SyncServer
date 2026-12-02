package ro.deiutzentertainment.nodefilesync.server;

import io.grpc.ServerInterceptors;
import io.grpc.ServerServiceDefinition;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import ro.deiutzentertainment.nodefilesync.core.ProtocolVersion;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollRequest;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollResponse;

/** The server's side of the sync protocol. Calls not implemented here answer UNIMPLEMENTED. */
public final class SyncServiceImpl extends SyncServiceGrpc.SyncServiceImplBase {

    private final DeviceRegistry registry;

    public SyncServiceImpl(DeviceRegistry registry) {
        this.registry = registry;
    }

    /** The service with every call except Enroll checked by {@link AuthInterceptor}. */
    public static ServerServiceDefinition withAuthentication(SyncServiceImpl service, DeviceRegistry registry) {
        return ServerInterceptors.intercept(service, new AuthInterceptor(registry));
    }

    @Override
    public void enroll(TEnrollRequest request, StreamObserver<TEnrollResponse> response) {
        if (!ProtocolVersion.isSupported(request.getProtocolVersion())) {
            response.onError(Status.FAILED_PRECONDITION.withDescription("protocol version "
                    + request.getProtocolVersion() + " is not supported by this server (it speaks "
                    + ProtocolVersion.CURRENT + "); update NodeFileSync on this device").asRuntimeException());
            return;
        }
        try {
            DeviceRegistry.Enrollment e = registry.enroll(request.getEnrollmentToken(), request.getRequestedName());
            response.onNext(TEnrollResponse.newBuilder().setDeviceId(e.deviceId()).setDeviceSecret(e.secret()).build());
            response.onCompleted();
        } catch (EnrollmentException e) {
            Status status = e.reason() == EnrollmentException.Reason.INVALID_NAME
                    ? Status.INVALID_ARGUMENT : Status.PERMISSION_DENIED;
            response.onError(status.withDescription(e.getMessage()).asRuntimeException());
        }
    }
}
