package io.github.animusxov.dispatch.incident;

import io.github.animusxov.dispatch.common.pagination.KeysetCursor;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds the list query with the Criteria API so that only the filters actually given end up in
 * the SQL. The shape is chosen to stay on an index (see PERFORMANCE.md):
 * <ul>
 *   <li>{@code agency_id = ?} first, then the order {@code created_at DESC, id DESC}, which matches
 *       {@code ix_incidents_agency_created} and the status/priority variants of it;</li>
 *   <li>keyset as {@code created_at <= :t AND (created_at < :t OR id < :id)}: equivalent to the row
 *       comparison {@code (created_at, id) < (:t, :id)}, and the first conjunct gives PostgreSQL an
 *       index bound so a deep page does not scan the rows before it;</li>
 *   <li>{@code q} as {@code lower(column) LIKE '%q%'}, matching the trigram GIN expression indexes.</li>
 * </ul>
 */
class IncidentSearchRepositoryImpl implements IncidentSearchRepository {

    private static final char LIKE_ESCAPE = '\\';

    @PersistenceContext
    private EntityManager em;

    @Override
    public List<Incident> search(long agencyId, IncidentFilter filter, KeysetCursor after, int limit) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Incident> query = cb.createQuery(Incident.class);
        Root<Incident> incident = query.from(Incident.class);
        incident.fetch("createdBy");

        Path<Instant> createdAt = incident.get("createdAt");
        Path<Long> id = incident.get("id");

        List<Predicate> where = new ArrayList<>();
        where.add(cb.equal(incident.get("agencyId"), agencyId));
        if (!filter.statuses().isEmpty()) {
            where.add(incident.get("status").in(filter.statuses()));
        }
        if (!filter.priorities().isEmpty()) {
            where.add(incident.get("priority").in(filter.priorities()));
        }
        if (!filter.types().isEmpty()) {
            where.add(incident.get("type").in(filter.types()));
        }
        if (filter.q() != null) {
            String pattern = "%" + escapeLike(filter.q().toLowerCase(Locale.ROOT)) + "%";
            where.add(cb.or(
                    cb.like(cb.lower(incident.get("address")), pattern, LIKE_ESCAPE),
                    cb.like(cb.lower(incident.get("description")), pattern, LIKE_ESCAPE)));
        }
        if (after != null) {
            where.add(cb.lessThanOrEqualTo(createdAt, after.timestamp()));
            where.add(cb.or(
                    cb.lessThan(createdAt, after.timestamp()),
                    cb.lessThan(id, after.id())));
        }

        query.select(incident)
                .where(where.toArray(Predicate[]::new))
                .orderBy(cb.desc(createdAt), cb.desc(id));
        return em.createQuery(query).setMaxResults(limit).getResultList();
    }

    static String escapeLike(String value) {
        StringBuilder escaped = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            if (c == '%' || c == '_' || c == LIKE_ESCAPE) {
                escaped.append(LIKE_ESCAPE);
            }
            escaped.append(c);
        }
        return escaped.toString();
    }
}
