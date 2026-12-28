// Copyright 2026 Digitilius and contributors
// SPDX-License-Identifier: Apache-2.0

package com.digitilius.jmixnotify.inbox;

import com.digitilius.jmixnotify.spi.NotificationActor;
import com.digitilius.jmixnotify.spi.NotificationHostSpi;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lightweight optional REST API for the current actor's in-app notification inbox.
 */
@RestController
@RequestMapping("${jmix.notify.inbox.rest-path:/jmix-notify/inbox}")
@ConditionalOnProperty(prefix = "jmix.notify.inbox", name = "rest-enabled", havingValue = "true", matchIfMissing = true)
public class InboxRestController {

    private final InboxService inboxService;
    private final NotificationHostSpi hostSpi;

    public InboxRestController(InboxService inboxService, NotificationHostSpi hostSpi) {
        this.inboxService = inboxService;
        this.hostSpi = hostSpi;
    }

    @GetMapping
    public ResponseEntity<List<InboxItemView>> list(
            @RequestParam(name = "unreadOnly", defaultValue = "false") boolean unreadOnly,
            @RequestParam(name = "limit", defaultValue = "50") int limit) {
        Optional<NotificationActor> actorOpt = hostSpi.currentActor();
        if (actorOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        NotificationActor actor = actorOpt.get();
        if (!hostSpi.canView(actor, actor.tenantId(), actor.userId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(inboxService.listItems(actor.tenantId(), actor.userId(), unreadOnly, limit));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<Map<String, Long>> unreadCount() {
        Optional<NotificationActor> actorOpt = hostSpi.currentActor();
        if (actorOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        NotificationActor actor = actorOpt.get();
        if (!hostSpi.canView(actor, actor.tenantId(), actor.userId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        long count = inboxService.countUnread(actor.tenantId(), actor.userId());
        return ResponseEntity.ok(Map.of("unreadCount", count));
    }

    @PostMapping("/{id}/read")
    public ResponseEntity<InboxItemView> markRead(@PathVariable("id") UUID id) {
        Optional<NotificationActor> actorOpt = hostSpi.currentActor();
        if (actorOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        NotificationActor actor = actorOpt.get();
        if (!hostSpi.canView(actor, actor.tenantId(), actor.userId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return inboxService.markAsRead(actor.tenantId(), actor.userId(), id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/read-all")
    public ResponseEntity<Map<String, Integer>> markAllRead() {
        Optional<NotificationActor> actorOpt = hostSpi.currentActor();
        if (actorOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        NotificationActor actor = actorOpt.get();
        if (!hostSpi.canView(actor, actor.tenantId(), actor.userId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        int updated = inboxService.markAllAsRead(actor.tenantId(), actor.userId());
        return ResponseEntity.ok(Map.of("updated", updated));
    }
}
