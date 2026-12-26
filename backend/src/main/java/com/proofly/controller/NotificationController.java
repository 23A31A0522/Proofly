package com.proofly.controller;

import com.proofly.dto.response.NotificationResponse;
import com.proofly.entity.User;
import com.proofly.service.NotificationService;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Notifications are personal: every endpoint acts on the caller's own rows and
 * takes no user id. There is no admin view of someone else's notifications,
 * deliberately -- the audit log is where oversight belongs.
 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public Page<NotificationResponse> list(
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @PageableDefault(size = 20) Pageable pageable,
            @AuthenticationPrincipal User user) {

        return notificationService.list(user, unreadOnly, pageable);
    }

    /** Polled by the header badge, so it stays a count and not a page of rows. */
    @GetMapping("/unread-count")
    public Map<String, Long> unreadCount(@AuthenticationPrincipal User user) {
        return Map.of("count", notificationService.unreadCount(user));
    }

    @PatchMapping("/{id}/read")
    public NotificationResponse markRead(@PathVariable Long id,
                                         @AuthenticationPrincipal User user) {
        return notificationService.markRead(id, user);
    }

    @PostMapping("/read-all")
    public Map<String, Integer> markAllRead(@AuthenticationPrincipal User user) {
        return Map.of("updated", notificationService.markAllRead(user));
    }
}
