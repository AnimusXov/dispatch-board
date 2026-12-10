package io.github.animusxov.dispatch.incident;

import io.github.animusxov.dispatch.common.pagination.KeysetCursor;
import java.util.List;

public interface IncidentSearchRepository {

    /**
     * One keyset page of an agency's incidents, newest first ({@code createdAt DESC, id DESC}),
     * with {@code createdBy} fetched.
     *
     * @param after last row of the previous page, or null for the first page
     * @param limit maximum rows to return
     */
    List<Incident> search(long agencyId, IncidentFilter filter, KeysetCursor after, int limit);
}
