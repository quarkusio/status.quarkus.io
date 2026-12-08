package io.quarkus.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import io.quarkus.status.github.GitHubService;
import io.quarkus.status.model.PullRequest;
import io.quarkus.status.model.StatusLine.BuildState;
import io.quarkus.status.model.StatusLine.BuildStatus;
import io.quarkus.status.model.SuspectPullRequests;

/**
 * Finds the pull requests merged between the last successful build and the first failing one: one of them most likely
 * turned the build red.
 */
@ApplicationScoped
public class SuspectPullRequestsService {

    private static final Logger LOG = Logger.getLogger(SuspectPullRequestsService.class);

    private static final String QUARKUS_REPOSITORY = "quarkusio/quarkus";
    private static final int MAX_CACHE_SIZE = 1000;

    @Inject
    GitHubService gitHubService;

    // a given range of commits always gives the same result so we can cache it forever
    private final Map<String, CompletableFuture<SuspectPullRequests>> cache = new ConcurrentHashMap<>();

    // looking for the pull requests is slow so we do it in the background, one range at a time to be gentle with GitHub
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    /**
     * Returns the suspect pull requests we already know about: the missing ones are looked for in the background and
     * will be available on a later call.
     */
    public List<SuspectPullRequests> find(BuildStatus buildStatus) {
        if (buildStatus == null || buildStatus.lastSuccess() == null || buildStatus.firstFailure() == null) {
            return List.of();
        }

        BuildState lastSuccess = buildStatus.lastSuccess();
        BuildState firstFailure = buildStatus.firstFailure();
        List<SuspectPullRequests> result = new ArrayList<>(2);
        find("Quarkus", QUARKUS_REPOSITORY, lastSuccess.quarkusSha(), firstFailure.quarkusSha()).ifPresent(result::add);
        // some builds test Quarkus itself, we don't want to list the same pull requests twice
        if (!QUARKUS_REPOSITORY.equals(buildStatus.repository())) {
            find("Project", buildStatus.repository(), lastSuccess.projectSha(), firstFailure.projectSha())
                    .ifPresent(result::add);
        }
        return result;
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }

    private Optional<SuspectPullRequests> find(String label, String repository, String baseSha, String headSha) {
        // without the first failing commit, the build broke before testing this repository
        if (isBlank(repository) || !repository.contains("/") || isBlank(headSha) || headSha.equals(baseSha)) {
            return Optional.empty();
        }
        if (isBlank(baseSha)) {
            return Optional.of(new SuspectPullRequests(label, repository, null, List.of(),
                    "the commit of the last success is unknown"));
        }

        if (cache.size() >= MAX_CACHE_SIZE) {
            cache.clear();
        }
        String key = repository + ":" + baseSha + ":" + headSha;
        CompletableFuture<SuspectPullRequests> suspects = cache.computeIfAbsent(key,
                k -> CompletableFuture.supplyAsync(() -> lookUp(label, repository, baseSha, headSha), executor));

        if (suspects.isCompletedExceptionally()) {
            // don't cache failures, we will try again on next refresh
            cache.remove(key, suspects);
            return Optional.empty();
        }
        return Optional.ofNullable(suspects.getNow(null));
    }

    private SuspectPullRequests lookUp(String label, String repository, String baseSha, String headSha) {
        String[] ownerAndName = repository.split("/", 2);
        try {
            Optional<List<PullRequest>> pullRequests = gitHubService.findMergedPullRequests(ownerAndName[0],
                    ownerAndName[1], baseSha, headSha);
            return new SuspectPullRequests(label, repository,
                    "https://github.com/" + repository + "/compare/" + baseSha + "..." + headSha,
                    pullRequests.orElse(List.of()), pullRequests.isPresent() ? null : "the pull requests could not be listed");
        } catch (Exception e) {
            LOG.warnf(e, "Unable to find the pull requests merged in %s between %s and %s", repository, baseSha, headSha);
            throw new CompletionException(e);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
