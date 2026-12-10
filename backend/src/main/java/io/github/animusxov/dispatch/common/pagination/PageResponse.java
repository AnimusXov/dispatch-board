package io.github.animusxov.dispatch.common.pagination;

import java.util.List;

/** One page of a keyset-paginated list; {@code nextCursor} is null on the last page. */
public record PageResponse<T>(List<T> items, String nextCursor) {
}
