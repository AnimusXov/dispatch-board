package io.github.animusxov.dispatch.incident;

import java.util.Set;

/** Optional list filters; empty sets and a blank {@code q} mean "no filter". */
public record IncidentFilter(Set<IncidentStatus> statuses, Set<Priority> priorities, Set<IncidentType> types,
                             String q) {

    public IncidentFilter {
        statuses = statuses == null ? Set.of() : Set.copyOf(statuses);
        priorities = priorities == null ? Set.of() : Set.copyOf(priorities);
        types = types == null ? Set.of() : Set.copyOf(types);
        q = q == null || q.isBlank() ? null : q.strip();
    }

    public static IncidentFilter none() {
        return new IncidentFilter(null, null, null, null);
    }
}
