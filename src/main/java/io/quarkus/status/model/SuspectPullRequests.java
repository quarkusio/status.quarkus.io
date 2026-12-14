package io.quarkus.status.model;

import java.util.List;

/**
 * The pull requests merged in a repository between the last successful build and the first failing one.
 *
 * @param compareUrl null if the commit of the last success is unknown
 * @param unlistedReason why the pull requests can't be listed, or null if they are listed
 */
public record SuspectPullRequests(String label, String repository, String compareUrl, List<PullRequest> pullRequests,
        String unlistedReason) {
}
