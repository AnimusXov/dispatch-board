package io.github.animusxov.dispatch.notification;

import io.github.animusxov.dispatch.common.TimeSource;
import io.github.animusxov.dispatch.common.error.ApiException;
import io.github.animusxov.dispatch.security.CurrentUser;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    static final int MAX_RESULTS = 50;

    private final NotificationRepository repository;
    private final TimeSource time;

    public NotificationService(NotificationRepository repository, TimeSource time) {
        this.repository = repository;
        this.time = time;
    }

    @Transactional(readOnly = true)
    public List<NotificationDto> list(CurrentUser user, boolean unreadOnly) {
        return repository.findVisible(user.agencyId(), user.id(), unreadOnly, Limit.of(MAX_RESULTS));
    }

    @Transactional
    public void markRead(CurrentUser user, long id) {
        repository.findVisible(id, user.agencyId(), user.id())
                .orElseThrow(() -> ApiException.notFound("Notification", id));
        repository.markRead(id, user.id(), time.now());
    }

    /** Persists a dispatched notification; called by the dispatcher's worker, outside any request. */
    @Transactional
    public NotificationDto store(NotificationRequest request) {
        Notification saved = repository.save(new Notification(request, time.now()));
        return new NotificationDto(saved.getId(), saved.getPriority(), saved.getMessage(), saved.getIncidentId(),
                saved.getCreatedAt(), false);
    }
}
