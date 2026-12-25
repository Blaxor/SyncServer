package ro.deiutzentertainment.nodefilesync.core.peer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(20)
class SwarmDownloadTest {

    private static final SwarmDownload.Limits QUICK = new SwarmDownload.Limits(2, 3, Duration.ofMillis(100),
            Duration.ofMillis(50));

    private final Map<String, byte[]> content = new LinkedHashMap<>();
    private final Map<String, byte[]> stored = new ConcurrentHashMap<>();

    /** A source holding the given chunks; a test changes how it answers by overriding {@link #answer}. */
    private class Fake implements ChunkSource {
        final String name;
        final Set<String> has;
        final List<String> requested = Collections.synchronizedList(new ArrayList<>());
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger mostRunning = new AtomicInteger();

        Fake(String name, Collection<String> has) {
            this.name = name;
            this.has = ConcurrentHashMap.newKeySet();
            this.has.addAll(has);
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public Set<String> held(Collection<String> chunkIds) throws Exception {
            Set<String> held = new HashSet<>(chunkIds);
            held.retainAll(has);
            return held;
        }

        @Override
        public final Optional<byte[]> fetch(String chunkId) throws Exception {
            requested.add(chunkId);
            mostRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
            try {
                return answer(chunkId);
            } finally {
                running.decrementAndGet();
            }
        }

        Optional<byte[]> answer(String chunkId) throws Exception {
            return Optional.of(content.get(chunkId));
        }
    }

    private List<String> chunks(int count) throws Exception {
        for (int i = 0; i < count; i++) {
            byte[] bytes = ("chunk " + i).getBytes(StandardCharsets.UTF_8);
            content.put(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), bytes);
        }
        return List.copyOf(content.keySet());
    }

    private Set<String> download(SwarmDownload swarm, List<String> ids) throws IOException {
        return swarm.run(ids, stored::put);
    }

    private void assertAllStored() {
        assertEquals(content.keySet(), stored.keySet());
        stored.forEach((id, bytes) -> assertEquals(new String(content.get(id), StandardCharsets.UTF_8),
                new String(bytes, StandardCharsets.UTF_8)));
    }

    @Test
    void chunksSpreadOverSeveralSourcesAreAllFetched() throws Exception {
        List<String> ids = chunks(40);
        Fake a = new Fake("a", ids.subList(0, 20));
        Fake b = new Fake("b", ids.subList(20, 40));

        assertEquals(Set.of(), download(new SwarmDownload(List.of(a, b), QUICK), ids));

        assertAllStored();
        assertEquals(20, a.requested.size());
        assertEquals(20, b.requested.size());
    }

    @Test
    void eachChunkIsRequestedOnceWhenEverySourceAnswers() throws Exception {
        List<String> ids = chunks(100);
        Fake a = new Fake("a", ids);
        Fake b = new Fake("b", ids);

        download(new SwarmDownload(List.of(a, b), new SwarmDownload.Limits(2, 3, Duration.ofSeconds(10),
                Duration.ofSeconds(5))), ids);

        assertAllStored();
        assertEquals(100, a.requested.size() + b.requested.size());
    }

    @Test
    void chunksAreRequestedInAnotherOrderEachTime() throws Exception {
        List<String> ids = chunks(50);
        Fake first = new Fake("a", ids);
        Fake second = new Fake("a", ids);
        SwarmDownload.Limits one = new SwarmDownload.Limits(1, 3, Duration.ofSeconds(1), Duration.ofSeconds(1));

        download(new SwarmDownload(List.of(first), one), ids);
        download(new SwarmDownload(List.of(second), one), ids);

        assertNotEquals(first.requested, second.requested);
    }

    @Test
    void aSourceNeverGetsMoreRequestsAtOnceThanAllowed() throws Exception {
        List<String> ids = chunks(30);
        Fake a = new Fake("a", ids) {
            @Override
            Optional<byte[]> answer(String chunkId) throws Exception {
                Thread.sleep(5);
                return super.answer(chunkId);
            }
        };

        download(new SwarmDownload(List.of(a), QUICK), ids);

        assertAllStored();
        assertEquals(2, a.mostRunning.get());
    }

    @Test
    void aFasterSourceServesMoreChunks() throws Exception {
        List<String> ids = chunks(60);
        Fake fast = new Fake("fast", ids);
        Fake slow = new Fake("slow", ids) {
            @Override
            Optional<byte[]> answer(String chunkId) throws Exception {
                Thread.sleep(50);
                return super.answer(chunkId);
            }
        };

        download(new SwarmDownload(List.of(slow, fast), QUICK), ids);

        assertAllStored();
        assertTrue(fast.requested.size() > slow.requested.size(),
                "fast " + fast.requested.size() + ", slow " + slow.requested.size());
    }

    @Test
    void aFailedRequestMovesToAnotherSource() throws Exception {
        List<String> ids = chunks(10);
        Fake failing = new Fake("failing", ids) {
            @Override
            Optional<byte[]> answer(String chunkId) throws Exception {
                throw new IOException("connection lost");
            }
        };

        assertEquals(Set.of(), download(new SwarmDownload(List.of(failing, new Fake("good", ids)), QUICK), ids));

        assertAllStored();
    }

    @Test
    void aSourceThatKeepsFailingIsSkippedAlsoInTheNextRun() throws Exception {
        List<String> ids = chunks(20);
        Fake failing = new Fake("failing", ids) {
            @Override
            Optional<byte[]> answer(String chunkId) throws Exception {
                throw new IOException("connection lost");
            }
        };
        SwarmDownload swarm = new SwarmDownload(List.of(failing), QUICK);

        assertEquals(new HashSet<>(ids), download(swarm, ids));
        int asked = failing.requested.size();
        download(swarm, ids);

        assertEquals(List.of("failing"), swarm.skipped());
        assertTrue(asked <= 4, "asked " + asked + " times");
        assertEquals(asked, failing.requested.size());
    }

    @Test
    void failuresBetweenGoodAnswersDoNotSkipASource() throws Exception {
        List<String> ids = chunks(30);
        AtomicInteger count = new AtomicInteger();
        Fake flaky = new Fake("flaky", ids) {
            @Override
            Optional<byte[]> answer(String chunkId) throws Exception {
                if (count.incrementAndGet() % 3 == 0) {
                    throw new IOException("lost once");
                }
                return super.answer(chunkId);
            }
        };
        SwarmDownload swarm = new SwarmDownload(List.of(flaky), new SwarmDownload.Limits(1, 2,
                Duration.ofMillis(100), Duration.ofMillis(50)));

        assertEquals(10, download(swarm, ids).size());

        assertEquals(List.of(), swarm.skipped());
        assertEquals(30, flaky.requested.size());
    }

    @Test
    void aChunkWithWrongContentIsNotStoredAndComesFromAnotherSource() throws Exception {
        List<String> ids = chunks(10);
        Fake wrong = new Fake("wrong", ids) {
            @Override
            Optional<byte[]> answer(String chunkId) {
                return Optional.of(new byte[]{1, 2, 3});
            }
        };
        SwarmDownload swarm = new SwarmDownload(List.of(wrong, new Fake("good", ids) {
            @Override
            Optional<byte[]> answer(String chunkId) throws Exception {
                Thread.sleep(10);
                return super.answer(chunkId);
            }
        }), QUICK);

        assertEquals(Set.of(), download(swarm, ids));

        assertAllStored();
        assertEquals(List.of("wrong"), swarm.skipped());
    }

    @Test
    void aChunkASourceNoLongerHoldsMovesOnWithoutBlamingTheSource() throws Exception {
        List<String> ids = chunks(10);
        Fake emptied = new Fake("emptied", ids) {
            @Override
            Optional<byte[]> answer(String chunkId) {
                return Optional.empty();
            }
        };
        SwarmDownload swarm = new SwarmDownload(List.of(emptied, new Fake("good", ids)), QUICK);

        assertEquals(Set.of(), download(swarm, ids));

        assertAllStored();
        assertEquals(List.of(), swarm.skipped());
    }

    @Test
    void aStuckLastRequestIsRepeatedElsewhereAndCancelled() throws Exception {
        List<String> ids = chunks(1);
        AtomicBoolean cancelled = new AtomicBoolean();
        CountDownLatch asked = new CountDownLatch(1);
        Fake stuck = new Fake("stuck", ids) {
            @Override
            Optional<byte[]> answer(String chunkId) throws Exception {
                asked.countDown();
                try {
                    Thread.sleep(60_000);
                } catch (InterruptedException e) {
                    cancelled.set(true);
                    throw e;
                }
                return Optional.empty();
            }
        };
        Fake good = new Fake("good", ids) {
            @Override
            public Set<String> held(Collection<String> chunkIds) throws Exception {
                asked.await();
                return super.held(chunkIds);
            }
        };
        SwarmDownload swarm = new SwarmDownload(List.of(stuck, good), QUICK);

        assertEquals(Set.of(), download(swarm, ids));

        assertAllStored();
        assertTrue(cancelled.get());
        assertEquals(List.of(), swarm.skipped());
    }

    @Test
    void aChunkIsNeverRequestedFromMoreThanTwoSourcesAtOnce() throws Exception {
        List<String> ids = chunks(1);
        AtomicInteger running = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        List<ChunkSource> slow = new ArrayList<>();
        for (String name : List.of("a", "b", "c", "d")) {
            slow.add(new Fake(name, ids) {
                @Override
                Optional<byte[]> answer(String chunkId) throws Exception {
                    most.accumulateAndGet(running.incrementAndGet(), Math::max);
                    try {
                        Thread.sleep(600);
                    } finally {
                        running.decrementAndGet();
                    }
                    return super.answer(chunkId);
                }
            });
        }

        download(new SwarmDownload(slow, QUICK), ids);

        assertAllStored();
        assertEquals(2, most.get());
    }

    @Test
    void anUnreachableSourceIsSkippedAndTheOthersFinish() throws Exception {
        List<String> ids = chunks(10);
        Fake unreachable = new Fake("unreachable", ids) {
            @Override
            public Set<String> held(Collection<String> chunkIds) throws Exception {
                throw new IOException("no route");
            }
        };
        Fake good = new Fake("good", ids) {
            @Override
            Optional<byte[]> answer(String chunkId) throws Exception {
                Thread.sleep(20);
                return super.answer(chunkId);
            }
        };
        SwarmDownload swarm = new SwarmDownload(List.of(unreachable, good), QUICK);

        assertEquals(Set.of(), download(swarm, ids));

        assertAllStored();
        assertEquals(List.of("unreachable"), swarm.skipped());
    }

    @Test
    void aSourceThatDoesNotAnswerDoesNotDelayTheEnd() throws Exception {
        List<String> ids = chunks(10);
        Fake silent = new Fake("silent", ids) {
            @Override
            public Set<String> held(Collection<String> chunkIds) throws Exception {
                Thread.sleep(60_000);
                return Set.of();
            }
        };

        assertEquals(Set.of(), download(new SwarmDownload(List.of(silent, new Fake("good", ids)), QUICK), ids));

        assertAllStored();
    }

    @Test
    void chunksASourceGainsDuringTheDownloadAreTakenFromIt() throws Exception {
        List<String> ids = chunks(2);
        CountDownLatch gained = new CountDownLatch(1);
        Fake growing = new Fake("growing", List.of()) {
            @Override
            Optional<byte[]> answer(String chunkId) throws Exception {
                gained.countDown();
                return super.answer(chunkId);
            }
        };
        Fake slow = new Fake("slow", List.of(ids.get(0))) {
            @Override
            Optional<byte[]> answer(String chunkId) throws Exception {
                growing.has.add(ids.get(1));
                gained.await();
                return super.answer(chunkId);
            }
        };

        assertEquals(Set.of(), download(new SwarmDownload(List.of(growing, slow), QUICK), ids));

        assertAllStored();
        assertEquals(List.of(ids.get(1)), growing.requested);
    }

    @Test
    void chunksNobodyHoldsAreReturnedAsMissing() throws Exception {
        List<String> ids = chunks(3);

        Set<String> missing = download(new SwarmDownload(List.of(new Fake("a", ids.subList(0, 2))), QUICK), ids);

        assertEquals(Set.of(ids.get(2)), missing);
        assertEquals(Set.copyOf(ids.subList(0, 2)), stored.keySet());
    }

    @Test
    void withoutSourcesEverythingIsMissing() throws Exception {
        List<String> ids = chunks(3);

        assertEquals(Set.copyOf(ids), download(new SwarmDownload(List.of(), QUICK), ids));
    }

    @Test
    void aFailureToStoreStopsTheDownload() throws Exception {
        List<String> ids = chunks(200);
        Fake a = new Fake("a", ids);

        IOException e = assertThrows(IOException.class, () -> new SwarmDownload(List.of(a), QUICK)
                .run(ids, (id, bytes) -> {
                    throw new IOException("No space left on device");
                }));

        assertEquals("No space left on device", e.getMessage());
        assertTrue(a.requested.size() < 10, "asked " + a.requested.size() + " times");
    }

    @Test
    void interruptingTheCallerEndsTheDownloadAndKeepsTheInterrupt() throws Exception {
        List<String> ids = chunks(5);
        CountDownLatch asked = new CountDownLatch(1);
        Fake stuck = new Fake("stuck", ids) {
            @Override
            Optional<byte[]> answer(String chunkId) throws Exception {
                asked.countDown();
                Thread.sleep(60_000);
                return Optional.empty();
            }
        };
        AtomicBoolean interrupted = new AtomicBoolean();
        Set<String> missing = ConcurrentHashMap.newKeySet();
        Thread caller = Thread.ofVirtual().start(() -> {
            try {
                missing.addAll(download(new SwarmDownload(List.of(stuck), QUICK), ids));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            interrupted.set(Thread.currentThread().isInterrupted());
        });
        asked.await();

        caller.interrupt();
        caller.join();

        assertTrue(interrupted.get());
        assertEquals(Set.copyOf(ids), missing);
        assertFalse(stuck.requested.isEmpty());
    }
}
