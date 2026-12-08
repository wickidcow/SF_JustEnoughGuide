package io.github.wickidcow.jegtest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.atomic.AtomicReference;
import java.util.Comparator;

public final class PinyinStartupProbeShutdownWitnessTest {
    private static int checks;
    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
    private interface Action { void run() throws Exception; }
    private static void refused(Action action) throws Exception {
        try { action.run(); } catch (IllegalStateException expected) { checks++; return; }
        throw new AssertionError("Unsafe witness accepted");
    }
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("jeg-shutdown-test-");
        try {
            Object prior = new Object();
            Path good = Files.createDirectory(root.resolve("good"));
            var witness = new PinyinStartupProbeShutdownWitness(good);
            refused(() -> witness.arm(prior, 5, false));
            refused(() -> witness.arm(prior, 0, true));
            witness.arm(prior, 5, true);
            check(witness.isArmed(), "Armed");
            refused(() -> witness.arm(prior, 5, true));
            refused(() -> witness.enter(new Object(), 6, true, 1000));
            refused(() -> witness.enter(prior, 7, true, 1000));
            refused(() -> witness.enter(prior, 6, false, 1000));
            refused(() -> witness.enter(prior, 6, true, 0));
            refused(() -> witness.verify(prior, 6, true, true, 0));
            AtomicReference<Throwable> error = new AtomicReference<>();
            Thread driver = Thread.ofPlatform().start(() -> {
                try {
                    long until = System.nanoTime() + 2_000_000_000L;
                    while (!Files.exists(good.resolve(PinyinStartupProbeShutdownWitness.ENTERED))) {
                        if (System.nanoTime() >= until) throw new AssertionError("Entry marker missing");
                        Thread.sleep(5L);
                    }
                    if (!Files.readString(good.resolve(PinyinStartupProbeShutdownWitness.ENTERED)).equals("entered\n")) {
                        throw new AssertionError("Entry marker malformed");
                    }
                    Path temporary = good.resolve("ack.tmp");
                    Files.writeString(temporary, "stop-queued\n");
                    Files.move(temporary, good.resolve(PinyinStartupProbeShutdownWitness.STOP_QUEUED), StandardCopyOption.ATOMIC_MOVE);
                } catch (Throwable failure) { error.set(failure); }
            });
            witness.enter(prior, 6, true, 3000);
            driver.join(3000);
            check(!driver.isAlive() && error.get() == null, "Driver completed handshake");
            refused(() -> witness.returned(new Object(), 6, true));
            witness.returned(prior, 6, true);
            refused(() -> witness.returned(prior, 6, true));
            refused(() -> witness.verify(prior, 6, false, true, 0));
            refused(() -> witness.verify(prior, 6, true, false, 0));
            refused(() -> witness.verify(prior, 7, true, true, 0));
            refused(() -> witness.verify(prior, 6, true, true, 1));
            refused(() -> witness.verify(new Object(), 6, true, true, 0));
            check(witness.verify(prior, 6, true, true, 0).contains("pending_index=true"), "Receipt accepted");
            Path stale = Files.createDirectory(root.resolve("stale"));
            Files.writeString(stale.resolve(PinyinStartupProbeShutdownWitness.STOP_QUEUED), "stop-queued\n");
            var staleWitness = new PinyinStartupProbeShutdownWitness(stale);
            refused(() -> staleWitness.arm(prior, 5, true));
            Path timeout = Files.createDirectory(root.resolve("timeout"));
            var timed = new PinyinStartupProbeShutdownWitness(timeout);
            timed.arm(prior, 5, true);
            refused(() -> timed.enter(prior, 6, true, 20));
            refused(() -> timed.returned(prior, 6, true));
            refused(() -> timed.verify(prior, 6, true, true, 0));
            Path malformed = Files.createDirectory(root.resolve("malformed"));
            var malformedWitness = new PinyinStartupProbeShutdownWitness(malformed);
            malformedWitness.arm(prior, 5, true);
            Files.writeString(malformed.resolve(PinyinStartupProbeShutdownWitness.STOP_QUEUED), "bad\n");
            refused(() -> malformedWitness.enter(prior, 6, true, 1000));
            refused(() -> malformedWitness.returned(prior, 6, true));
            System.out.println("PinyinStartupProbeShutdownWitnessTest PASS " + checks + " assertions");
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
    }
}
