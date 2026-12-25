package ro.deiutzentertainment.nodefilesync.core.peer;

import ro.deiutzentertainment.nodefilesync.core.chunk.Chunk;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fetches chunks from several sources at once. Each source is asked for the chunks it holds in random
 * order, a few at a time, and gets its next request when one finishes, so faster sources serve more.
 * A chunk is requested from one source; only when a source has nothing else to do does it repeat a
 * request that is taking long elsewhere, and the first good answer wins.
 *
 * <p>A source that cannot be reached or keeps failing is skipped, also in later runs of the same object.
 * Runs of one object must not overlap.
 */
public final class SwarmDownload {

    /**
     * @param requestsPerSource requests one source gets at the same time
     * @param failuresToSkip    failed requests in a row after which a source is skipped
     * @param repeatAfter       how long a request may take before another source is asked for the same chunk
     * @param askAgainAfter     how often a source is asked again which chunks it holds
     */
    public record Limits(int requestsPerSource, int failuresToSkip, Duration repeatAfter, Duration askAgainAfter) {
        public static final Limits DEFAULT = new Limits(4, 3, Duration.ofSeconds(2), Duration.ofSeconds(5));
    }

    /** Receives each chunk once, after its content was checked. Called from several threads at once. */
    @FunctionalInterface
    public interface Store {
        void store(String chunkId, byte[] bytes) throws IOException;
    }

    /** Requests for the same chunk that may run at the same time. */
    private static final int MAX_REQUESTS_PER_CHUNK = 2;

    private final List<ChunkSource> sources;
    private final Limits limits;
    private final List<ChunkSource> skipped = new CopyOnWriteArrayList<>();

    public SwarmDownload(List<ChunkSource> sources, Limits limits) {
        this.sources = List.copyOf(sources);
        this.limits = limits;
    }

    /**
     * Fetches the chunks and returns the ids of those no source delivered. When the calling thread is
     * interrupted, the download ends early and the thread stays interrupted.
     *
     * @throws IOException when a chunk could not be stored; the download stops at the first such failure
     */
    public Set<String> run(Collection<String> chunkIds, Store store) throws IOException {
        return new Run(chunkIds, store).download();
    }

    /** The names of the sources that are no longer asked. */
    public List<String> skipped() {
        return skipped.stream().map(ChunkSource::name).toList();
    }

    /** One request in progress. */
    private record Request(Thread thread, long startedNanos) {
    }

    /** What one run knows about a source. Guarded by the run's lock. */
    private static final class Peer {
        final ChunkSource source;
        /** Chunks the source holds and was not asked for yet; may contain chunks delivered since. */
        final Deque<String> queue = new ArrayDeque<>();
        /** Every chunk the source said it holds. */
        final Set<String> known = new HashSet<>();
        /** The source has said at least once what it holds. */
        boolean ready;
        boolean skipped;
        int failuresInARow;
        /** The thread that asks what the source holds. */
        Thread asker;

        Peer(ChunkSource source) {
            this.source = source;
        }
    }

    /** One download. Its lock (this object) guards every field and is never held while a source or the store works. */
    private final class Run {
        private final Store store;
        private final List<Peer> peers = new ArrayList<>();
        /** Chunks not delivered yet. */
        private final Set<String> left;
        /** Requests in progress for chunks not delivered yet. */
        private final Map<String, List<Request>> requests = new HashMap<>();
        private boolean over;
        private Throwable failure;

        Run(Collection<String> chunkIds, Store store) {
            this.store = store;
            this.left = new HashSet<>(chunkIds);
            for (ChunkSource source : sources) {
                if (!skipped.contains(source)) {
                    peers.add(new Peer(source));
                }
            }
        }

        Set<String> download() throws IOException {
            boolean interrupted = false;
            // Closing the executor waits for its threads, so nothing is stored after this method returns.
            try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
                for (Peer peer : peers) {
                    threads.execute(() -> stopOnError(() -> askWhatIsHeld(peer)));
                    for (int i = 0; i < limits.requestsPerSource(); i++) {
                        threads.execute(() -> stopOnError(() -> fetchChunks(peer)));
                    }
                }
                interrupted = !waitUntilOver();
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
            return result();
        }

        /** Returns false when the calling thread was interrupted. */
        private synchronized boolean waitUntilOver() {
            endIfNothingToDo();
            try {
                while (!over) {
                    wait();
                }
                return true;
            } catch (InterruptedException e) {
                end();
                return false;
            }
        }

        private synchronized Set<String> result() throws IOException {
            switch (failure) {
                case null -> {
                    return Set.copyOf(left);
                }
                case IOException e -> throw e;
                case RuntimeException e -> throw e;
                case Error e -> throw e;
                default -> throw new IllegalStateException(failure);
            }
        }

        private void stopOnError(Work work) {
            try {
                work.run();
            } catch (IOException | RuntimeException | Error e) {
                synchronized (this) {
                    if (failure == null) {
                        failure = e;
                    }
                    end();
                }
            }
        }

        // ---- what each source holds

        private void askWhatIsHeld(Peer peer) {
            synchronized (this) {
                if (over) {
                    return;
                }
                peer.asker = Thread.currentThread();
            }
            while (true) {
                Set<String> unknown = notKnownFrom(peer);
                try {
                    Set<String> held = unknown.isEmpty() ? Set.of() : peer.source.held(unknown);
                    addHeld(peer, held);
                } catch (Exception e) {
                    askFailed(peer);
                }
                if (isDone(peer)) {
                    return;
                }
                try {
                    Thread.sleep(limits.askAgainAfter());
                } catch (InterruptedException e) {
                    return; // the download is over
                }
            }
        }

        private synchronized Set<String> notKnownFrom(Peer peer) {
            Set<String> unknown = new HashSet<>(left);
            unknown.removeAll(peer.known);
            return unknown;
        }

        private synchronized void addHeld(Peer peer, Set<String> held) {
            List<String> added = new ArrayList<>();
            for (String id : held) {
                if (left.contains(id) && peer.known.add(id)) {
                    added.add(id);
                }
            }
            Collections.shuffle(added);
            peer.queue.addAll(added);
            peer.ready = true;
            endIfNothingToDo();
            notifyAll();
        }

        private synchronized void askFailed(Peer peer) {
            if (over) {
                return;
            }
            if (peer.ready) {
                countFailure(peer);
            } else {
                skip(peer);
            }
            endIfNothingToDo();
        }

        private synchronized boolean isDone(Peer peer) {
            return over || peer.skipped;
        }

        // ---- fetching

        private void fetchChunks(Peer peer) throws IOException {
            String id;
            while ((id = nextFor(peer)) != null) {
                byte[] bytes = null;
                boolean failed = false;
                try {
                    Optional<byte[]> answer = peer.source.fetch(id);
                    if (answer.isPresent() && Chunk.idOf(answer.get()).equals(id)) {
                        bytes = answer.get();
                    } else {
                        failed = answer.isPresent();
                    }
                } catch (Exception e) {
                    failed = true;
                }
                if (finished(peer, id, bytes != null, failed)) {
                    store.store(id, bytes);
                }
            }
        }

        /** Waits for a chunk to request from the source and registers the request; null when there is no more work. */
        private synchronized String nextFor(Peer peer) {
            while (!isDone(peer)) {
                String id = freeChunk(peer);
                if (id == null) {
                    id = slowChunk(peer);
                }
                if (id != null) {
                    requests.computeIfAbsent(id, key -> new ArrayList<>())
                            .add(new Request(Thread.currentThread(), System.nanoTime()));
                    return id;
                }
                try {
                    // Woken when something changes; the time limit is for requests that become slow.
                    wait(Math.max(1, limits.repeatAfter().toMillis() / 4));
                } catch (InterruptedException e) {
                    return null;
                }
            }
            return null;
        }

        /** Takes a chunk nobody is asked for from the source's queue; null when there is none. */
        private String freeChunk(Peer peer) {
            for (int i = peer.queue.size(); i > 0; i--) {
                String id = peer.queue.poll();
                if (requests.containsKey(id)) {
                    peer.queue.add(id); // in progress elsewhere, may still fail there
                } else if (left.contains(id)) {
                    return id;
                }
            }
            return null;
        }

        /** Takes a chunk whose only request takes long from the source's queue; null when there is none. */
        private String slowChunk(Peer peer) {
            long now = System.nanoTime();
            for (String id : peer.queue) {
                List<Request> running = requests.get(id);
                if (running != null && running.size() < MAX_REQUESTS_PER_CHUNK
                        && now - running.getFirst().startedNanos() >= limits.repeatAfter().toNanos()) {
                    peer.queue.remove(id);
                    return id;
                }
            }
            return null;
        }

        /**
         * Ends the calling thread's request. Returns true when this was the first good answer for the
         * chunk, which the caller must store; the other requests for it are cancelled.
         */
        private synchronized boolean finished(Peer peer, String id, boolean good, boolean failed) {
            boolean needed = left.contains(id);
            List<Request> running = requests.getOrDefault(id, new ArrayList<>());
            running.removeIf(request -> request.thread() == Thread.currentThread());
            if (running.isEmpty()) {
                requests.remove(id);
            }
            // Requests are cancelled only while registered, so after this no late interrupt can reach the store.
            Thread.interrupted();
            if (over) {
                return false;
            }
            if (good) {
                peer.failuresInARow = 0;
                left.remove(id);
                requests.remove(id);
                running.forEach(request -> request.thread().interrupt());
            } else if (failed && needed) {
                countFailure(peer);
            }
            endIfNothingToDo();
            notifyAll();
            return good && needed;
        }

        // ---- skipping and ending; the caller holds the lock

        private void countFailure(Peer peer) {
            peer.failuresInARow++;
            if (peer.failuresInARow >= limits.failuresToSkip()) {
                skip(peer);
            }
        }

        private void skip(Peer peer) {
            if (peer.skipped) {
                return;
            }
            peer.skipped = true;
            skipped.add(peer.source);
            if (peer.asker != null) {
                peer.asker.interrupt();
            }
            notifyAll();
        }

        private void endIfNothingToDo() {
            if (left.isEmpty() || requests.isEmpty() && peers.stream().noneMatch(this::mayDeliver)) {
                end();
            }
        }

        private boolean mayDeliver(Peer peer) {
            if (peer.skipped) {
                return false;
            }
            while (!peer.queue.isEmpty() && !left.contains(peer.queue.peek())) {
                peer.queue.poll();
            }
            return !peer.ready || !peer.queue.isEmpty();
        }

        private void end() {
            over = true;
            for (Peer peer : peers) {
                if (peer.asker != null) {
                    peer.asker.interrupt();
                }
            }
            requests.values().forEach(running -> running.forEach(request -> request.thread().interrupt()));
            notifyAll();
        }
    }

    /** Work of one thread of a run. */
    @FunctionalInterface
    private interface Work {
        void run() throws IOException;
    }
}
