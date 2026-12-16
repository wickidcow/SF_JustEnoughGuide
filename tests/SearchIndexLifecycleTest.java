package com.balugaq.jeg.api;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

public final class SearchIndexLifecycleTest {
    private record Index(Set<String> items, Map<String, String> outputs) {}
    private static int checks;

    private static void check(boolean result, String reason) {
        checks++;
        if (!result) throw new AssertionError(reason);
    }

    public static void main(String[] args) throws InterruptedException {
        Index empty = new Index(Set.of(), Map.of());
        Index first = new Index(Set.of("A"), Map.of("A", "first"));
        Index second = new Index(Set.of("B"), Map.of("B", "second"));
        SearchIndexLifecycle<Index> life = new SearchIndexLifecycle<>(empty);
        check(life.request() == null, "closed lifecycle must refuse work");
        life.open();
        var a = life.request();
        check(life.isCurrent(a), "initial generation admitted");
        check(life.snapshot() == empty, "partial generation must stay invisible");
        check(life.publish(a, first), "initial generation published");
        check(!life.publish(a, second), "generation cannot publish twice");
        var b = life.request();
        var c = life.request();
        check(!life.isCurrent(b) && life.isCurrent(c), "new request supersedes pending work");
        life.abandon(b);
        check(life.isCurrent(c), "old failure must not abandon current work");
        check(!life.publish(b, second), "stale generation refused");
        check(life.snapshot() == first, "old complete generation retained while rebuilding");
        CountDownLatch captured = new CountDownLatch(1);
        CountDownLatch published = new CountDownLatch(1);
        AtomicReference<Index> observed = new AtomicReference<>();
        Thread reader = Thread.ofPlatform().start(() -> {
            Index held = life.snapshot();
            captured.countDown();
            try {
                published.await();
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                return;
            }
            observed.set(held);
        });
        captured.await();
        check(life.publish(c, second), "current generation published");
        published.countDown();
        reader.join();
        check(observed.get() == first && observed.get().outputs().containsKey("A"), "paused reader retains coherent generation");
        check(life.snapshot() == second && life.snapshot().outputs().containsKey("B"), "new reader sees new complete generation");
        var d = life.request();
        Index cleared = new Index(second.items(), Map.of());
        check(!life.replaceSnapshot(first, cleared), "stale edit cannot erase a newer index");
        check(life.replaceSnapshot(second, cleared), "active index can be edited during a rebuild");
        check(life.snapshot() == cleared && second.outputs().containsKey("B"), "old readers remain detached");
        check(life.isCurrent(d) && life.publish(d, second), "cache clear does not cancel the rebuild");
        d = life.request();
        life.retire();
        check(!life.replaceSnapshot(empty, first), "an edit cannot reactivate a retired index");
        check(!life.isCurrent(d) && life.request() == null, "shutdown retires all pending work");
        check(!life.publish(d, first) && life.snapshot() == empty, "shutdown cannot be repopulated by old task");
        life.open();
        var e = life.request();
        check(!life.publish(d, first) && life.isCurrent(e), "old generation cannot publish after reload");
        life.abandon(e);
        check(!life.isCurrent(e) && life.snapshot() == empty, "failed current generation leaves previous snapshot untouched");
        check(life.publish(life.request(), first), "new generation can recover after failure");
        System.out.println("SearchIndexLifecycleTest PASS " + checks + " assertions");
    }
}
