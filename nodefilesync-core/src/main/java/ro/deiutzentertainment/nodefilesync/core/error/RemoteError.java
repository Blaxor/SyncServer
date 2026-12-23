package ro.deiutzentertainment.nodefilesync.core.error;

import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;

import java.util.Optional;

/** Carries an {@link ErrorCode} from the server to a device, next to the status of a failed call. */
public final class RemoteError {

    private static final Metadata.Key<String> CODE_KEY =
            Metadata.Key.of("error-code", Metadata.ASCII_STRING_MARSHALLER);

    private RemoteError() {
    }

    /** The error the server answers a call with. */
    public static StatusRuntimeException of(Status status, ErrorCode code, String description) {
        return status.withDescription(description).asRuntimeException(trailers(code));
    }

    /** The metadata that carries the code, for a call that is closed without an exception. */
    public static Metadata trailers(ErrorCode code) {
        Metadata trailers = new Metadata();
        trailers.put(CODE_KEY, code.id());
        return trailers;
    }

    /** The code the server sent with a failed call, or empty when it sent none or one this version does not know. */
    public static Optional<ErrorCode> code(Throwable failure) {
        Metadata trailers = Status.trailersFromThrowable(failure);
        return Optional.ofNullable(trailers == null ? null : trailers.get(CODE_KEY)).flatMap(ErrorCode::of);
    }
}
