package io.github.animusxov.dispatch.notification;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** Notifications visible to a user: agency-wide ones plus those addressed to them. */
    @Query("""
            select new io.github.animusxov.dispatch.notification.NotificationDto(
                n.id, n.priority, n.message, n.incidentId, n.createdAt,
                case when r.id is not null then true else false end)
            from Notification n
            left join NotificationRead r on r.id.notificationId = n.id and r.id.userId = :userId
            where n.agencyId = :agencyId
              and (n.recipientUserId is null or n.recipientUserId = :userId)
              and (:unreadOnly = false or r.id is null)
            order by n.createdAt desc, n.id desc
            """)
    List<NotificationDto> findVisible(@Param("agencyId") Long agencyId, @Param("userId") Long userId,
                                      @Param("unreadOnly") boolean unreadOnly, Limit limit);

    @Query("""
            select n from Notification n
            where n.id = :id and n.agencyId = :agencyId
              and (n.recipientUserId is null or n.recipientUserId = :userId)
            """)
    Optional<Notification> findVisible(@Param("id") Long id, @Param("agencyId") Long agencyId,
                                       @Param("userId") Long userId);

    /** Idempotent: marking an already read notification again is a no-op. */
    @Modifying
    @Query(value = """
            INSERT INTO notification_reads (notification_id, user_id, read_at)
            VALUES (:notificationId, :userId, :readAt)
            ON CONFLICT (notification_id, user_id) DO NOTHING
            """, nativeQuery = true)
    int markRead(@Param("notificationId") Long notificationId, @Param("userId") Long userId,
                 @Param("readAt") Instant readAt);
}
