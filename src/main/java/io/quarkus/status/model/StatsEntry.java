package io.quarkus.status.model;

public record StatsEntry(String entryName,
        String timeWindow,
        Integer created,
        Integer createdAndClosedNow,
        Integer createdAndOpenNow,
        Integer closed,
        Integer createdAndClosed) {
}
