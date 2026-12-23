package ro.deiutzentertainment.nodefilesync.server.cli;

import ro.deiutzentertainment.nodefilesync.core.device.ClockOffset;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderStatus;
import ro.deiutzentertainment.nodefilesync.proto.TEnrolledDevice;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollmentToken;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;
import ro.deiutzentertainment.nodefilesync.server.DeviceRegistry;
import ro.deiutzentertainment.nodefilesync.server.FolderMoveException;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** The server's administration commands. */
@Command(name = "admin", mixinStandardHelpOptions = true, description = "Run and manage the server",
        subcommands = {AdminCommand.Start.class, AdminCommand.Token.class, AdminCommand.Device.class,
                AdminCommand.Folder.class, AdminCommand.Status.class})
final class AdminCommand implements Runnable {

    @Spec
    CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(spec.commandLine().getOut());
    }

    @Command(name = "start", mixinStandardHelpOptions = true, description = "Start the server and keep it running")
    static final class Start implements java.util.concurrent.Callable<Integer> {

        @CommandLine.Mixin
        StateOptions where;

        @Option(names = "--listen", paramLabel = "<host:port>", defaultValue = "${env:NODEFILESYNC_LISTEN}",
                description = "address to listen on, the server's Tailscale address (default: ${DEFAULT-VALUE})")
        String listen;

        @Spec
        CommandSpec spec;

        @Override
        public Integer call() throws Exception {
            PrintWriter out = spec.commandLine().getOut();
            PrintWriter err = spec.commandLine().getErr();
            if (listen == null || listen.isBlank()) {
                err.println(ErrorCode.BAD_OPTION.in("error: give the address to listen on with --listen <host:port>"));
                return 2;
            }
            InetSocketAddress address;
            try {
                address = Addresses.parse(listen);
            } catch (IllegalArgumentException e) {
                err.println(ErrorCode.BAD_ADDRESS.in("error: " + e.getMessage()));
                return 2;
            }
            ServerRuntime runtime;
            try {
                runtime = ServerRuntime.start(where.state(), where.files(), address, AdminExecution.lockWait);
            } catch (ServerRuntime.StartException | IOException | RuntimeException e) {
                err.println(ErrorCode.of(e, ErrorCode.COMMAND_FAILED).in("error: " + e.getMessage()));
                return 1;
            }
            Runtime.getRuntime().addShutdownHook(new Thread(runtime::close));
            out.println("NodeFileSync server listening on " + address.getHostString() + ":" + runtime.port());
            out.flush();
            runtime.awaitTermination();
            return 0;
        }
    }

    @Command(name = "token", mixinStandardHelpOptions = true, description = "Enrollment tokens",
            subcommands = {TokenCreate.class, TokenList.class, TokenRevoke.class})
    static final class Token implements Runnable {
        @Spec
        CommandSpec spec;

        @Override
        public void run() {
            spec.commandLine().usage(spec.commandLine().getOut());
        }
    }

    @Command(name = "create", mixinStandardHelpOptions = true, description = "Create a one-time token that lets a new device enroll")
    static final class TokenCreate extends AdminOperation {

        @Option(names = "--valid-hours", paramLabel = "<hours>", defaultValue = "24",
                description = "how long the token can be used (default: ${DEFAULT-VALUE})")
        long validHours;

        @Override
        int run(ServerServices services, PrintWriter out, PrintWriter err) {
            if (validHours <= 0) {
                err.println(ErrorCode.BAD_OPTION.in("error: --valid-hours must be at least 1"));
                return 2;
            }
            DeviceRegistry.CreatedToken t = services.registry().createToken(Duration.ofHours(validHours));
            out.println("token:   " + t.token());
            out.println("id:      " + t.id());
            out.println("expires: " + Instant.ofEpochMilli(t.expiresMillis()));
            out.println("It can be used once. On the new device run:");
            out.println("  nodefilesync enroll <server-address>:<port> --token " + t.token() + " --name <device-name>");
            return 0;
        }
    }

    @Command(name = "list", mixinStandardHelpOptions = true, description = "List tokens that can still be used")
    static final class TokenList extends AdminOperation {
        @Override
        int run(ServerServices services, PrintWriter out, PrintWriter err) {
            List<TEnrollmentToken> tokens = services.registry().tokens();
            if (tokens.isEmpty()) {
                out.println("no open tokens");
                return 0;
            }
            for (TEnrollmentToken t : tokens) {
                out.println(t.getTokenId() + "  expires " + Instant.ofEpochMilli(t.getExpiresMillis()));
            }
            return 0;
        }
    }

    @Command(name = "revoke", mixinStandardHelpOptions = true, description = "Revoke a token so it can no longer be used")
    static final class TokenRevoke extends AdminOperation {
        @Parameters(paramLabel = "<id>", description = "the token id from 'admin token list'")
        String id;

        @Override
        int run(ServerServices services, PrintWriter out, PrintWriter err) {
            if (!services.registry().revokeToken(id)) {
                err.println(ErrorCode.NO_OPEN_TOKEN.in("error: no open token with id " + id));
                return 1;
            }
            out.println("revoked token " + id);
            return 0;
        }
    }

    @Command(name = "device", mixinStandardHelpOptions = true, description = "Enrolled devices", subcommands = {DeviceList.class, DeviceRemove.class})
    static final class Device implements Runnable {
        @Spec
        CommandSpec spec;

        @Override
        public void run() {
            spec.commandLine().usage(spec.commandLine().getOut());
        }
    }

    @Command(name = "list", mixinStandardHelpOptions = true, description = "List enrolled devices")
    static final class DeviceList extends AdminOperation {
        @Override
        int run(ServerServices services, PrintWriter out, PrintWriter err) {
            List<TEnrolledDevice> devices = services.registry().devices();
            if (devices.isEmpty()) {
                out.println("no enrolled devices");
                return 0;
            }
            devices.sort(Comparator.comparing(d -> d.getName().toLowerCase(Locale.ROOT)));
            for (TEnrolledDevice d : devices) {
                String seen = d.getLastSeenMillis() == 0 ? "never" : Instant.ofEpochMilli(d.getLastSeenMillis()).toString();
                long warning = services.clockWarning().toMillis();
                String clock = "  clock " + ClockOffset.describe(d.getClockOffsetMillis())
                        + (ClockOffset.isWrong(d.getClockOffsetMillis(), warning)
                        ? "  (clock warning: more than " + services.clockWarning().toMinutes() + " min off)" : "");
                out.println(d.getName() + "  id " + d.getDeviceId() + "  last seen " + seen + clock);
            }
            return 0;
        }
    }

    @Command(name = "remove", mixinStandardHelpOptions = true, description = "Remove a device; its calls are refused from now on. Files are not touched")
    static final class DeviceRemove extends AdminOperation {
        @Parameters(paramLabel = "<device>", description = "device name or id")
        String device;

        @Option(names = "--reason", paramLabel = "<text>", description = "told to the device when it calls again")
        String reason;

        @Override
        int run(ServerServices services, PrintWriter out, PrintWriter err) {
            Optional<TEnrolledDevice> found = services.registry().deviceByIdOrName(device);
            if (found.isEmpty()) {
                err.println(ErrorCode.NO_SUCH_DEVICE.in("error: no enrolled device named or with id " + device));
                return 1;
            }
            TEnrolledDevice d = found.get();
            services.registry().remove(d.getDeviceId(), reason == null ? "removed by the administrator" : reason);
            services.coordinator().releaseNotes();
            out.println("removed device " + d.getName() + " (" + d.getDeviceId() + ")");
            out.println("Also remove it from your Tailscale network so it can no longer reach the server.");
            return 0;
        }
    }

    @Command(name = "folder", mixinStandardHelpOptions = true, description = "Shares on the server", subcommands = {FolderLocation.class, FolderUnshare.class, FolderPause.class,
        FolderResume.class})
    static final class Folder implements Runnable {
        @Spec
        CommandSpec spec;

        @Override
        public void run() {
            spec.commandLine().usage(spec.commandLine().getOut());
        }
    }

    @Command(name = "unshare", mixinStandardHelpOptions = true, description = "End sharing of a share on every device; all files stay where they are")
    static final class FolderUnshare extends AdminOperation implements AdminOperation.Confirmed {
        @Parameters(index = "0", paramLabel = "<name>", description = "share name")
        String name;

        @Option(names = "--yes", description = "do not ask first")
        boolean yes;

        @Override
        public boolean yes() {
            return yes;
        }

        @Override
        public String question() {
            return "End sharing of '" + name + "' on every device? The server's files and every device's files stay;"
                    + " devices stop syncing it and its id is retired.";
        }

        @Override
        int run(ServerServices services, PrintWriter out, PrintWriter err) {
            String folded = name.toLowerCase(Locale.ROOT);
            Optional<TServerFolder> share = services.state().folders().stream()
                    .filter(f -> f.getName().toLowerCase(Locale.ROOT).equals(folded)).findFirst();
            if (share.isEmpty()) {
                err.println(ErrorCode.SHARE_NOT_FOUND.in("error: no share named " + name));
                return 1;
            }
            if (!services.retirer().retire(share.get().getFolderId())) {
                err.println(ErrorCode.SHARE_BEING_MOVED.in(
                        "error: the share is being moved; try again when the move is done"));
                return 1;
            }
            out.println("ended sharing of " + share.get().getName() + "; the files stay at " + share.get().getPath());
            out.println("Devices stop syncing it and keep their files the next time they connect."
                    + " Sharing it again creates a new share from one copy, after the folder above is emptied or moved.");
            return 0;
        }
    }

    @Command(name = "status", mixinStandardHelpOptions = true, description = "Whether the server watches each share's folder, and what it found")
    static final class Status extends AdminOperation {
        @Override
        int run(ServerServices services, PrintWriter out, PrintWriter err) {
            ShareWatchers watchers = services.watchers();
            out.println(watchers == null ? "watcher: not running (no server is running)" : "watcher: running");
            for (TServerFolder share : services.state().folders()) {
                String id = share.getFolderId();
                FolderStatus s = watchers == null ? null : watchers.status().stream()
                        .filter(f -> f.name().equals(share.getName())).findFirst().orElse(null);
                String state = services.state().watchPaused(id) ? "paused" : s == null ? "not watched" : s.state();
                String last = s == null || s.lastSync() == null ? "never" : s.lastSync().toString();
                out.println(share.getName() + "  " + state + "  last look " + last
                        + (s != null && !s.watching() && !services.state().watchPaused(id)
                        ? "  (not watched; found by the rescan)" : ""));
                if (s != null) {
                    s.notReady().forEach(p -> out.println("  not ready: " + p));
                    s.changing().forEach(p -> out.println("  changing for 5 minutes or more: " + p));
                    if (!s.problem().isEmpty()) {
                        out.println("  problem: " + s.problem());
                    }
                }
            }
            return 0;
        }
    }

    @Command(name = "pause", mixinStandardHelpOptions = true, description = "Stop looking for edits made directly in a share's folder on the server")
    static final class FolderPause extends AdminOperation {
        @Parameters(index = "0", paramLabel = "<name>", description = "share name")
        String name;

        @Override
        int run(ServerServices services, PrintWriter out, PrintWriter err) {
            return setPaused(services, name, true, out, err);
        }
    }

    @Command(name = "resume", mixinStandardHelpOptions = true, description = "Look for edits made directly in a share's folder again, starting with a scan")
    static final class FolderResume extends AdminOperation {
        @Parameters(index = "0", paramLabel = "<name>", description = "share name")
        String name;

        @Override
        int run(ServerServices services, PrintWriter out, PrintWriter err) {
            return setPaused(services, name, false, out, err);
        }
    }

    private static int setPaused(ServerServices services, String name, boolean paused, PrintWriter out,
                                 PrintWriter err) {
        String folded = name.toLowerCase(Locale.ROOT);
        Optional<TServerFolder> share = services.state().folders().stream()
                .filter(f -> f.getName().toLowerCase(Locale.ROOT).equals(folded)).findFirst();
        if (share.isEmpty()) {
            err.println(ErrorCode.SHARE_NOT_FOUND.in("error: no share named " + name));
            return 1;
        }
        services.state().setWatchPaused(share.get().getFolderId(), paused);
        if (services.watchers() != null) {
            services.watchers().refresh();
        }
        out.println((paused ? "paused " : "resumed ") + share.get().getName()
                + (paused ? ": edits made in its folder on the server are not sent until it is resumed"
                : ": its folder is scanned now and edits made in it are sent"));
        return 0;
    }

    @Command(name = "location", mixinStandardHelpOptions = true, description = "Show where a share is stored, or move it to a new path")
    static final class FolderLocation extends AdminOperation {
        @Parameters(index = "0", paramLabel = "<name>", description = "share name")
        String name;

        @Parameters(index = "1", arity = "0..1", paramLabel = "<path>", description = "new location")
        Path path;

        @Override
        int run(ServerServices services, PrintWriter out, PrintWriter err) {
            String folded = name.toLowerCase(Locale.ROOT);
            Optional<TServerFolder> share = services.state().folders().stream()
                    .filter(f -> f.getName().toLowerCase(Locale.ROOT).equals(folded)).findFirst();
            if (share.isEmpty()) {
                err.println(ErrorCode.SHARE_NOT_FOUND.in("error: no share named " + name));
                return 1;
            }
            if (path == null) {
                out.println(share.get().getPath());
                return 0;
            }
            Path destination = path.toAbsolutePath().normalize();
            try {
                services.mover().move(share.get().getFolderId(), destination);
            } catch (FolderMoveException e) {
                err.println(e.code().in("error: " + e.getMessage()));
                return 1;
            }
            out.println("moved " + share.get().getName() + " to " + destination);
            return 0;
        }
    }
}
