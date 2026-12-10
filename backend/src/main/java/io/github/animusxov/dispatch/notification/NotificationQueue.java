package io.github.animusxov.dispatch.notification;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Unbounded, thread-safe queue that hands out the most urgent notification first (P1 before P2
 * ...) and, within one priority, in arrival order. {@link PriorityBlockingQueue} alone is not
 * FIFO for equal elements, hence the sequence number as a tie-breaker.
 */
final class NotificationQueue {

    private record Entry(NotificationRequest request, long sequence) {
    }

    private static final Comparator<Entry> ORDER = Comparator
            .comparing((Entry e) -> e.request().priority())
            .thenComparingLong(Entry::sequence);

    private final PriorityBlockingQueue<Entry> queue = new PriorityBlockingQueue<>(64, ORDER);
    private final AtomicLong sequence = new AtomicLong();

    void offer(NotificationRequest request) {
        queue.offer(new Entry(request, sequence.getAndIncrement()));
    }

    /** Blocks until an element is available. */
    NotificationRequest take() throws InterruptedException {
        return queue.take().request();
    }

    /** @return the next element, or null if none arrives within the timeout */
    NotificationRequest poll(long timeout, TimeUnit unit) throws InterruptedException {
        Entry entry = queue.poll(timeout, unit);
        return entry == null ? null : entry.request();
    }

    int size() {
        return queue.size();
    }

    /** Removes and returns everything still queued, in delivery order. */
    List<NotificationRequest> drain() {
        List<Entry> entries = new ArrayList<>();
        queue.drainTo(entries);
        entries.sort(ORDER);
        return entries.stream().map(Entry::request).toList();
    }
}
