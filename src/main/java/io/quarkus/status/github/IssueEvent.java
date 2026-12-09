package io.quarkus.status.github;

import java.time.Instant;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * The issue of a CI job was closed (the build passed) or reopened (the build failed).
 */
@RegisterForReflection
public record IssueEvent(Instant date, boolean reopened) {
}
