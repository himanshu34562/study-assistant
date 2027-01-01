package io.github.himanshu34562.study.notification;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * GET /notifications: the newest ones, for when the page opens. GET /notifications/stream: new
 * ones as they happen. The stream needs the Bearer header like any other request, so browsers
 * must read it with fetch(), not EventSource (docs/DESIGN.md).
 */
@RestController
@RequestMapping("/notifications")
class NotificationController {

    private static final int LIST_LIMIT = 50;
    private static final int REPLAY_LIMIT = 100;

    private final NotificationRepository notifications;
    private final NotificationStreams streams;

    NotificationController(NotificationRepository notifications, NotificationStreams streams) {
        this.notifications = notifications;
        this.streams = streams;
    }

    @GetMapping
    List<NotificationView> newest(@AuthenticationPrincipal Jwt jwt) {
        return notifications.findNewest(userId(jwt), LIST_LIMIT).stream().map(NotificationView::of).toList();
    }

    // Last-Event-ID is the SSE standard's header: a client that reconnects names the last event it
    // got, and first receives what it missed.
    @GetMapping("/stream")
    SseEmitter stream(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader(name = "Last-Event-ID", required = false) UUID lastSeen) {
        UUID userId = userId(jwt);
        return streams.open(userId, jwt.getExpiresAt(),
                () -> lastSeen == null ? List.of() : notifications.findAfter(userId, lastSeen, REPLAY_LIMIT));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
