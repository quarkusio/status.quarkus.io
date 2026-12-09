package io.quarkus.status.github;

import java.time.Instant;
import java.util.List;

/**
 * When the issue of a CI job was created, and its closed (the build passed) and reopened (the build failed) events,
 * oldest first.
 *
 * @param open whether the issue was open when we got the events: its current state may be more recent than them
 */
public record IssueEvents(Instant createdAt, boolean open, List<IssueEvent> events) {
}
