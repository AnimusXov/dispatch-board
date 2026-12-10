package io.github.animusxov.dispatch.notification;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.animusxov.dispatch.incident.Priority;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class NotificationQueueTest {

    private static NotificationRequest request(Priority priority, String message) {
        return NotificationRequest.forAgency(1, priority, message, null);
    }

    @Test
    void deliversMostUrgentFirst() throws Exception {
        NotificationQueue queue = new NotificationQueue();
        queue.offer(request(Priority.P4, "p4"));
        queue.offer(request(Priority.P2, "p2"));
        queue.offer(request(Priority.P1, "p1"));
        queue.offer(request(Priority.P3, "p3"));

        List<String> order = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            order.add(queue.take().message());
        }
        assertThat(order).containsExactly("p1", "p2", "p3", "p4");
    }

    @Test
    void isFifoWithinOnePriority() throws Exception {
        NotificationQueue queue = new NotificationQueue();
        for (int i = 0; i < 100; i++) {
            queue.offer(request(Priority.P2, "p2-" + i));
            queue.offer(request(Priority.P1, "p1-" + i));
        }

        List<String> order = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            order.add(queue.take().message());
        }
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            expected.add("p1-" + i);
        }
        for (int i = 0; i < 100; i++) {
            expected.add("p2-" + i);
        }
        assertThat(order).containsExactlyElementsOf(expected);
    }

    @Test
    void lateP1OvertakesQueuedLowerPriorities() throws Exception {
        NotificationQueue queue = new NotificationQueue();
        queue.offer(request(Priority.P3, "first"));
        queue.offer(request(Priority.P3, "second"));
        queue.offer(request(Priority.P1, "urgent"));

        assertThat(queue.take().message()).isEqualTo("urgent");
        assertThat(queue.take().message()).isEqualTo("first");
        assertThat(queue.drain()).extracting(NotificationRequest::message).containsExactly("second");
        assertThat(queue.size()).isZero();
    }

    @Test
    void pollTimesOutWhenEmpty() throws Exception {
        assertThat(new NotificationQueue().poll(10, TimeUnit.MILLISECONDS)).isNull();
    }

    @Test
    void acceptsConcurrentProducers() throws Exception {
        NotificationQueue queue = new NotificationQueue();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch done = new CountDownLatch(8);
        for (int t = 0; t < 8; t++) {
            pool.submit(() -> {
                for (int i = 0; i < 1000; i++) {
                    queue.offer(request(Priority.values()[i % 4], "m"));
                }
                done.countDown();
            });
        }
        assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        pool.shutdown();

        Priority previous = Priority.P1;
        for (int i = 0; i < 8000; i++) {
            Priority current = queue.take().priority();
            assertThat(current.compareTo(previous)).isGreaterThanOrEqualTo(0);
            previous = current;
        }
        assertThat(queue.size()).isZero();
    }
}
