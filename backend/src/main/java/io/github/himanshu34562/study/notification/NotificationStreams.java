package io.github.himanshu34562.study.notification;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter.SseEventBuilder;

/**
 * The open SSE connections, per user. In this process's memory only: with several copies of the
 * app, a push would have to reach the copy that holds the connection (Phase 6).
 *
 * <p>An open stream costs a socket and a little memory, not a thread: Spring MVC gives the request
 * thread back once the controller returns, and we write from virtual threads when there is news.
 */
@Component
class NotificationStreams {

    static final int MAX_PER_USER = 5;

    private final Map<UUID, Set<Stream>> open = new ConcurrentHashMap<>();

    /**
     * Opens a stream that lives until the token expires. missed is asked for only after the
     * stream is registered: the other way round, a notification arriving in between would be lost.
     */
    SseEmitter open(UUID userId, Instant tokenExpiry, Supplier<List<Notification>> missed) {
        // At least 1 s: the JWT check tolerates a little clock difference, so a token may be just
        // past its expiry here, and a timeout of 0 would mean "never".
        long timeout = Math.max(1000, Duration.between(Instant.now(), tokenExpiry).toMillis());
        Stream stream = new Stream(new SseEmitter(timeout));
        open.compute(userId, (id, streams) -> {  // compute is atomic per key
            Set<Stream> all = streams == null ? ConcurrentHashMap.newKeySet() : streams;
            if (all.size() >= MAX_PER_USER) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        "Too many open notification streams. Close one first.");
            }
            all.add(stream);
            return all;
        });
        stream.emitter.onCompletion(() -> remove(userId, stream));  // also after errors and timeouts
        stream.emitter.onTimeout(stream.emitter::complete);  // end normally, not with a 503
        try {
            stream.start(missed);
        } catch (RuntimeException e) {
            remove(userId, stream);  // the response never started, so onCompletion won't come
            throw e;
        }
        return stream.emitter;
    }

    // One virtual thread per connection: a client that reads slowly holds up only its own.
    void push(Notification notification) {
        open.getOrDefault(notification.userId(), Set.of())
                .forEach(stream -> Thread.startVirtualThread(() -> stream.send(notification)));
    }

    // Comment lines, which SSE clients ignore. They keep proxies from closing a quiet connection,
    // and writing is the only way to notice that a client is gone.
    @Scheduled(fixedDelayString = "${app.notification.heartbeat}", initialDelayString = "${app.notification.heartbeat}")
    void heartbeat() {
        open.values().forEach(streams -> streams.forEach(stream -> Thread.startVirtualThread(stream::heartbeat)));
    }

    // Before the web server stops. Otherwise its graceful shutdown waits for these open requests.
    @EventListener(ContextClosedEvent.class)
    void closeAll() {
        open.values().forEach(streams -> streams.forEach(stream -> stream.emitter.complete()));
    }

    int count(UUID userId) {
        return open.getOrDefault(userId, Set.of()).size();
    }

    private void remove(UUID userId, Stream stream) {
        open.computeIfPresent(userId, (id, streams) -> {
            streams.remove(stream);
            return streams.isEmpty() ? null : streams;  // null removes the key
        });
    }

    /** One connection. The lock keeps the replay and live pushes apart. */
    private static final class Stream {

        private final SseEmitter emitter;
        // Not synchronized: in Java 21 that would pin a virtual thread to its carrier while it waits.
        private final ReentrantLock lock = new ReentrantLock();
        private final Set<UUID> replayed = new HashSet<>();

        Stream(SseEmitter emitter) {
            this.emitter = emitter;
        }

        void start(Supplier<List<Notification>> missed) {
            lock.lock();
            try {
                write(SseEmitter.event().comment("connected"));  // sends the headers right away
                for (Notification n : missed.get()) {
                    replayed.add(n.id());
                    write(event(n));
                }
            } finally {
                lock.unlock();
            }
        }

        void send(Notification n) {
            lock.lock();
            try {
                if (!replayed.contains(n.id())) {  // arrived during the replay: already sent
                    write(event(n));
                }
            } finally {
                lock.unlock();
            }
        }

        void heartbeat() {
            if (lock.tryLock()) {  // busy writing = no heartbeat needed, and waiting ones don't pile up
                try {
                    write(SseEmitter.event().comment("heartbeat"));
                } finally {
                    lock.unlock();
                }
            }
        }

        private static SseEventBuilder event(Notification n) {
            return SseEmitter.event().id(n.id().toString()).name("notification").data(NotificationView.of(n));
        }

        private void write(SseEventBuilder event) {
            try {
                emitter.send(event);
            } catch (IOException | IllegalStateException e) {
                // The client is gone or the stream has ended. The container notices the failed
                // write itself and ends the request, which calls onCompletion.
            }
        }
    }
}
