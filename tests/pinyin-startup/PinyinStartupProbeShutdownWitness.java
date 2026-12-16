package io.github.wickidcow.jegtest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/** Disposable fixture handshake: an external stop is queued before the provider returns. */
final class PinyinStartupProbeShutdownWitness {
    static final String ENTERED = "probe-shutdown-scan-entered.txt";
    static final String STOP_QUEUED = "probe-shutdown-scan-stop-queued.txt";
    private final Path directory;
    private volatile boolean armed;
    private boolean entered;
    private boolean acknowledged;
    private boolean returned;
    private Object complete;
    private int before;

    PinyinStartupProbeShutdownWitness(Path directory) {
        this.directory = Objects.requireNonNull(directory);
    }

    boolean isArmed() {
        return armed;
    }

    void arm(Object snapshot, int calls, boolean owner) {
        require(owner && !armed && snapshot != null && calls > 0, "Invalid shutdown scan admission");
        require(!Files.exists(directory.resolve(ENTERED)) && !Files.exists(directory.resolve(STOP_QUEUED)),
            "Stale shutdown scan handshake");
        complete = snapshot;
        before = calls;
        armed = true;
    }

    void enter(Object current, int calls, boolean owner, long timeoutMillis) throws IOException, InterruptedException {
        require(owner && armed && !entered && current == complete && calls == before + 1,
            "Provider did not enter the pending generation on its owner");
        require(timeoutMillis > 0 && timeoutMillis <= 5000, "Invalid fixture wait budget");
        entered = true;
        Path marker = directory.resolve(ENTERED);
        Path temporary = directory.resolve(ENTERED + ".tmp");
        Files.writeString(temporary, "entered\n", StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        Files.move(temporary, marker, StandardCopyOption.ATOMIC_MOVE);
        Path stop = directory.resolve(STOP_QUEUED);
        long start = System.nanoTime();
        long budget = TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        while (!Files.exists(stop)) {
            require(System.nanoTime() - start < budget, "External stop was not queued while provider was entered");
            Thread.sleep(10L);
        }
        require(Files.readString(stop).equals("stop-queued\n"), "Invalid external stop acknowledgement");
        acknowledged = true;
    }

    void returned(Object current, int calls, boolean owner) {
        require(owner && entered && acknowledged && !returned && current == complete && calls == before + 1,
            "Provider return did not preserve the previous complete index");
        returned = true;
    }

    String verify(Object current, int calls, boolean owner, boolean stopping, int invalidCalls) {
        require(owner && stopping && armed && entered && acknowledged && returned && current == complete
            && calls == before + 1 && invalidCalls == 0, "Pending scan was not retained until shutdown");
        return "pending_index=true\nprovider_after_arm=1\nprovider_owner=true\nstop_enqueued=true\ncallback_returned=true\n";
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
