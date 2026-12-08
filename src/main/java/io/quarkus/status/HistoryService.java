package io.quarkus.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import io.quarkus.status.github.GitHubService;
import io.quarkus.status.github.Issue;
import io.quarkus.status.github.IssueEvent;
import io.quarkus.status.github.IssueEvents;
import io.quarkus.status.model.History;

/**
 * Keeps the closed and reopened events of the CI issues, from which the history is rebuilt.
 * <p>
 * Getting them is slow: adding them to the queries of the status makes GitHub fail, and GitHub only returns up to date
 * events when asked for one issue at a time. So we get them in the background, one issue at a time, and then only the
 * new ones, at most every hour: the history is per day anyway.
 */
@ApplicationScoped
public class HistoryService {

    private static final Logger LOG = Logger.getLogger(HistoryService.class);

    private static final long REFRESH_EVERY_MINUTES = 60;
    // the clocks of GitHub and ours may differ a bit
    private static final long FETCH_OVERLAP_MINUTES = 5;

    @Inject
    GitHubService gitHubService;

    private final Map<String, IssueEvents> eventsByIssueId = new ConcurrentHashMap<>();
    private final Map<String, Instant> fetchedAtByIssueId = new ConcurrentHashMap<>();

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean refreshing = new AtomicBoolean();

    /**
     * Returns the history, where the issues we don't have the events of yet are counted as unknown, and gets the new
     * events in the background: they will be taken into account on a later call.
     */
    public History history(Collection<Issue> issues) {
        List<Issue> currentIssues = List.copyOf(issues);
        if (refreshing.compareAndSet(false, true)) {
            executor.execute(() -> {
                try {
                    refresh(currentIssues);
                } finally {
                    refreshing.set(false);
                }
            });
        }

        return History.of(currentIssues, eventsByIssueId, LocalDate.now(ZoneOffset.UTC));
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }

    private void refresh(List<Issue> issues) {
        Instant now = Instant.now();
        Instant start = History.start(LocalDate.now(ZoneOffset.UTC));

        // forget the issues we don't track anymore
        Set<String> issueIds = new HashSet<>();
        issues.forEach(issue -> issueIds.add(issue.id()));
        eventsByIssueId.keySet().retainAll(issueIds);
        fetchedAtByIssueId.keySet().retainAll(issueIds);

        int failures = 0;
        Exception lastFailure = null;
        for (String issueId : issueIds) {
            Instant fetchedAt = fetchedAtByIssueId.get(issueId);
            if (fetchedAt != null && fetchedAt.isAfter(now.minus(REFRESH_EVERY_MINUTES, ChronoUnit.MINUTES))) {
                continue;
            }
            Instant since = fetchedAt == null || fetchedAt.isBefore(start) ? start
                    : fetchedAt.minus(FETCH_OVERLAP_MINUTES, ChronoUnit.MINUTES);
            try {
                eventsByIssueId.put(issueId,
                        merge(eventsByIssueId.get(issueId), gitHubService.findIssueEvents(issueId, since), start));
                fetchedAtByIssueId.put(issueId, now);
            } catch (Exception e) {
                if (executor.isShutdown()) {
                    return;
                }
                // we will try again on next refresh
                failures++;
                lastFailure = e;
            }
        }
        if (failures > 0) {
            LOG.warnf(lastFailure, "Unable to get the events of %d CI issues", failures);
        }
    }

    /**
     * Adds the new events and drops the ones we don't need anymore: we keep the last one before the start of the
     * history, as it tells us in which state the issue was at the start.
     */
    private static IssueEvents merge(IssueEvents known, Optional<IssueEvents> fetchedIssue, Instant start) {
        if (fetchedIssue.isEmpty()) {
            // the issue doesn't exist anymore
            return known != null ? known : new IssueEvents(null, false, List.of());
        }
        IssueEvents fetched = fetchedIssue.get();

        List<IssueEvent> events = new ArrayList<>(known != null ? known.events() : List.of());
        Instant lastKnown = events.isEmpty() ? Instant.MIN : events.get(events.size() - 1).date();
        fetched.events().stream().filter(event -> event.date().isAfter(lastKnown)).forEach(events::add);
        events.sort(Comparator.comparing(IssueEvent::date));

        int firstKept = 0;
        while (firstKept + 1 < events.size() && events.get(firstKept + 1).date().isBefore(start)) {
            firstKept++;
        }
        return new IssueEvents(fetched.createdAt(), fetched.open(), List.copyOf(events.subList(firstKept, events.size())));
    }
}
