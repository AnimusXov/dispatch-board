package io.github.animusxov.dispatch.realtime;

/** Envelope of every message on {@code /topic/agency.{agencyId}}. */
public record RealtimeMessage(RealtimeMessageType type, Object payload) {
}
