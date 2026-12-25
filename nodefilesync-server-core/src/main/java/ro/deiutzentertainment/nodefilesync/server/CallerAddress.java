package ro.deiutzentertainment.nodefilesync.server;

import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.Grpc;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;

import java.net.InetSocketAddress;
import java.util.Optional;

/** Lets a call find out the network address it came from. */
final class CallerAddress implements ServerInterceptor {

    private static final Context.Key<String> ADDRESS = Context.key("caller-address");

    /** The IP address of the current call's device, or empty when it did not come over the network. */
    static Optional<String> current() {
        return Optional.ofNullable(ADDRESS.get());
    }

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(ServerCall<ReqT, RespT> call, Metadata headers,
                                                                 ServerCallHandler<ReqT, RespT> next) {
        if (call.getAttributes().get(Grpc.TRANSPORT_ATTR_REMOTE_ADDR) instanceof InetSocketAddress remote) {
            Context context = Context.current().withValue(ADDRESS, remote.getAddress().getHostAddress());
            return Contexts.interceptCall(context, call, headers, next);
        }
        return next.startCall(call, headers);
    }
}
