package io.github.animusxov.dispatch.unit;

/** Published inside the transaction; broadcast as {@code UNIT_UPDATED} only after commit. */
public record UnitChangedEvent(long agencyId, UnitDto unit) {
}
