package io.github.animusxov.dispatch.realtime;

public final class AgencyTopics {

    public static final String PREFIX = "/topic/agency.";

    private AgencyTopics() {
    }

    public static String forAgency(long agencyId) {
        return PREFIX + agencyId;
    }
}
