package io.github.animusxov.dispatch.notification;

import io.github.animusxov.dispatch.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Operation(summary = "Notifications for the caller, newest first (max 50)")
    @GetMapping
    public List<NotificationDto> list(@AuthenticationPrincipal CurrentUser user,
                                      @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return notificationService.list(user, unreadOnly);
    }

    @Operation(summary = "Mark a notification as read for the caller")
    @PostMapping("/{id}/read")
    public ResponseEntity<Void> markRead(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        notificationService.markRead(user, id);
        return ResponseEntity.noContent().build();
    }
}
