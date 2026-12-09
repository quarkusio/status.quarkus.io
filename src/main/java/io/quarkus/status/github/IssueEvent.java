package io.quarkus.status.github;

import java.time.Instant;

/**
 * The issue of a CI job was closed (the build passed) or reopened (the build failed).
 */
public record IssueEvent(Instant date, boolean reopened) {
}
