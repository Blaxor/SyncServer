package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderRegistryLocator;
import ro.deiutzentertainment.nodefilesync.core.device.DeviceCredentialsFile;
import ro.deiutzentertainment.nodefilesync.core.device.ClockOffset;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.RemoteError;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.manifest.RefusedEntry;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/** Sends folders to the server this device is enrolled with and prints progress and results. */
public final class SyncRunner {

    private SyncRunner() {
    }

    /** The saved enrollment of this device, if it has one. */
    public static Optional<TDeviceCredentials> credentials() throws IOException {
        return DeviceCredentialsFile.read(ClientStateRoot.get().resolve(DeviceCredentialsFile.FILE_NAME));
    }

    /** Syncs each folder in turn; returns 0 when all of them finished, 1 otherwise. */
    public static int run(TDeviceCredentials credentials, List<FolderRecord> folders, PrintStream out, PrintStream err) {
        Path stateRoot = ClientStateRoot.get();
        ManagedChannel channel = open(credentials);
        int exit = 0;
        try {
            FolderSync sync = new FolderSync(channel, credentials, stateRoot);
            try {
                PendingLeaves.flush(stateRoot, sync);
            } catch (IOException e) {
                err.println(ErrorCode.LEAVE_NOT_FINISHED.in(
                        "could not tell the server about folders this device left: " + e.getMessage()));
            }
            for (FolderRecord folder : folders) {
                if (!syncOne(sync, folder, credentials.getServerAddress(), out, err)) {
                    exit = 1;
                }
            }
        } finally {
            close(channel);
        }
        return exit;
    }

    /** A plain connection to the server this device is enrolled with. */
    public static ManagedChannel open(TDeviceCredentials credentials) {
        return NettyChannelBuilder.forTarget(credentials.getServerAddress()).usePlaintext().build();
    }

    public static void close(ManagedChannel channel) {
        channel.shutdownNow();
        try {
            channel.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static boolean syncOne(FolderSync sync, FolderRecord folder, String address, PrintStream out,
                                   PrintStream err) {
        String name = folder.name();
        int[] lastTenth = {-1};
        try {
            FolderSync.Outcome o = sync.sync(folder, new FolderSync.Progress() {
                @Override
                public void transferred(long done, long total) {
                    int tenth = total == 0 ? 10 : (int) (done * 10 / total);
                    if (tenth != lastTenth[0]) {
                        lastTenth[0] = tenth;
                        out.println(name + ": " + tenth * 10 + "% (" + size(done) + " of " + size(total) + ")");
                    }
                }

                @Override
                public void deleted(String relativePath, String byDevice) {
                    out.println(name + ": deleted " + relativePath + " (" + deletedBy(byDevice) + ")");
                }

                @Override
                public void removedLeftovers(int files, long bytes) {
                    out.println(leftoversRemoved(name, files, bytes));
                }

                @Override
                public void holding(int deletions, Duration hold) {
                    out.println(name + ": holding " + deletions + " deletions for " + hold.toSeconds()
                            + " s; they are sent if no further deletion appears");
                }
            });
            report(name, o, out, true);
            return true;
        } catch (FolderSync.ShareEndedException e) {
            try {
                FolderLeave.dropLocal(folder, FolderRegistryLocator.open(), ClientStateRoot.get());
            } catch (IOException io) {
                err.println(ErrorCode.LEAVE_NOT_FINISHED.in(
                        name + ": could not finish leaving the ended share: " + io.getMessage()));
                return false;
            }
            out.println(e.code().in(name + ": " + e.getMessage() + " (files at " + folder.localPath() + ")"));
            return true;
        } catch (FolderSync.SyncException e) {
            err.println(e.code().in(name + ": " + e.getMessage()));
        } catch (StatusRuntimeException e) {
            err.println(name + ": " + describe(e, address));
        } catch (IOException | RuntimeException e) {
            err.println(ErrorCode.of(e, ErrorCode.SYNC_FAILED).in(name + ": sync failed: " + e.getMessage()));
        }
        return false;
    }

    /** Prints what a sync did; a sync that changed nothing prints "up to date" only when asked to. */
    public static void report(String name, FolderSync.Outcome o, PrintStream out, boolean announceUpToDate) {
        if (o.entriesSent() == 0 && o.entriesReceived() == 0 && o.deletionsSent() == 0
                && o.deletionsApplied() == 0 && o.refusedByServer().isEmpty()) {
            if (announceUpToDate) {
                out.println(name + ": up to date (server version " + o.version() + ")");
            }
        } else {
            if (o.entriesReceived() > 0) {
                out.println(name + ": received " + o.entriesReceived() + " entries");
            }
            out.println(name + ": sent " + o.entriesSent() + " entries, server version " + o.version());
            if (o.deletionsSent() > 0) {
                out.println(name + ": sent " + o.deletionsSent() + " deletions");
            }
            if (o.deletionsApplied() > 0) {
                out.println(name + ": removed " + o.deletionsApplied() + " entries deleted on another device");
            }
        }
        for (RefusedEntry r : o.kept()) {
            out.println(name + ": kept: " + r.relativePath() + " (" + r.reason() + ")");
        }
        if (!o.deletionsStopped().isEmpty()) {
            out.println(name + ": deletions stopped: " + o.deletionsStopped());
        }
        for (RefusedEntry r : o.refusedHere()) {
            out.println(name + ": not sent: " + r.relativePath() + " (" + r.reason() + ")");
        }
        for (RefusedEntry r : o.refusedByServer()) {
            out.println(name + ": refused by the server: " + r.relativePath() + " (" + r.reason() + ")");
        }
        for (RefusedEntry r : o.notTaken()) {
            out.println(name + ": not taken: " + r.relativePath() + " (" + r.reason() + ")");
        }
        for (String p : o.notReady()) {
            out.println(name + ": not ready: " + p + " (locked or still changing; tried again next sync)");
        }
        for (String p : o.waiting()) {
            out.println(name + ": waiting: " + p + " (the file is open; replaced on a later sync)");
        }
        if (o.pausedForSpace()) {
            out.println(ErrorCode.DEVICE_DISK_FULL.in(
                    name + ": paused: not enough free space to download; free space, then sync again"));
        }
        if (o.clockWarning()) {
            out.println(name + ": warning: this device's clock is " + ClockOffset.describe(o.clockOffsetMillis())
                    + "; set the clock right so the newest change wins");
        }
        if (o.serverCopyIncomplete()) {
            out.println(name + ": the server has not written every file yet; sync again later");
        }
    }

    /** Who deleted an entry, in words: this device when no name is given. */
    public static String deletedBy(String deviceName) {
        return deviceName == null || deviceName.isEmpty() ? "by this device" : "by device " + deviceName;
    }

    /** The line that tells how much data of downloads that will not go on was removed from a folder. */
    public static String leftoversRemoved(String folder, int files, long bytes) {
        return folder + ": removed " + files + " leftover download files (" + size(bytes) + ")";
    }

    /** The code of a failed call: the one the server sent, or one that fits the status when it sent none. */
    public static ErrorCode code(StatusRuntimeException e) {
        return RemoteError.code(e).orElseGet(() -> switch (e.getStatus().getCode()) {
            case UNAVAILABLE, DEADLINE_EXCEEDED -> ErrorCode.SERVER_UNREACHABLE;
            case RESOURCE_EXHAUSTED -> ErrorCode.SERVER_DISK_FULL;
            case UNAUTHENTICATED, PERMISSION_DENIED -> ErrorCode.DEVICE_REFUSED;
            default -> ErrorCode.SERVER_ERROR;
        });
    }

    /** A server error in plain words, with its code. */
    public static String describe(StatusRuntimeException e, String address) {
        String detail = e.getStatus().getDescription() == null ? "" : e.getStatus().getDescription();
        ErrorCode code = code(e);
        return code.in(switch (code) {
            case SERVER_UNREACHABLE -> "cannot reach the server at " + address
                    + (detail.isEmpty() ? "" : " (" + detail + ")") + "; sync again when it is back";
            case SERVER_DISK_FULL -> "the server disk is full; the chunks already sent are kept,"
                    + " free space on the server, then sync again";
            case DEVICE_REFUSED, DEVICE_REMOVED -> "the server refused this device: " + detail;
            case SERVER_ERROR -> "the server answered " + e.getStatus().getCode()
                    + (detail.isEmpty() ? "" : ": " + detail);
            default -> "the server answered: " + (detail.isEmpty() ? code.meaning() : detail);
        });
    }

    /** A byte count as B, KiB, MiB or GiB with one decimal. */
    public static String size(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        String[] units = {"KiB", "MiB", "GiB", "TiB"};
        double v = bytes;
        int u = -1;
        while (v >= 1024 && u < units.length - 1) {
            v /= 1024;
            u++;
        }
        return String.format(Locale.ROOT, "%.1f %s", v, units[u]);
    }
}
