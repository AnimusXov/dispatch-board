package io.github.animusxov.dispatch.common.pagination;

/** Page size rules shared by the list endpoints: default 50, clamped to 1..200. */
public final class PageSize {

    public static final int DEFAULT = 50;
    public static final int MAX = 200;

    private PageSize() {
    }

    public static int clamp(Integer requested) {
        if (requested == null) {
            return DEFAULT;
        }
        return Math.max(1, Math.min(MAX, requested));
    }
}
