package io.quarkus.status.model;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.quarkus.runtime.annotations.RegisterForReflection;
import io.quarkus.status.github.Issue;
import io.quarkus.status.github.IssueEvent;
import io.quarkus.status.github.IssueEvents;

/**
 * How many CI jobs failed and passed each day, rebuilt from when their issues were closed (the build passed) and reopened
 * (the build failed).
 * <p>
 * The geometry is computed here so that the template only has to draw: x is in percents so that the chart stretches
 * with the page, y is in pixels.
 */
@RegisterForReflection
public record History(List<Day> days) {

    public static final int DAYS = 60;

    public static final int HEIGHT = 140;
    private static final int PLOT_TOP = 16;
    private static final int PLOT_BOTTOM = 118;
    private static final double BAR_GAP_PERCENT = 0.6;
    private static final int TICK_EVERY_DAYS = 7;

    private static final DateTimeFormatter TICK_FORMATTER = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);

    /**
     * @param failing the jobs that failed at least once that day
     * @param passing the jobs that didn't fail that day
     * @param unknown the jobs we don't have the events of yet
     */
    @RegisterForReflection
    public record Day(LocalDate date, int failing, int passing, int unknown) {

        public int total() {
            return failing + passing + unknown;
        }
    }

    /**
     * @param segments stacked from the bottom: passing, failing, unknown
     */
    @RegisterForReflection
    public record Bar(Day day, String x, String width, List<Segment> segments) {
    }

    /**
     * @param kind passing, failing or unknown
     */
    @RegisterForReflection
    public record Segment(String kind, int y, int height) {
    }

    @RegisterForReflection
    public record Tick(String x, String label) {
    }

    /**
     * @return the start of the first day of the history
     */
    public static Instant start(LocalDate today) {
        return today.minusDays(DAYS - 1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    /**
     * @param eventsByIssueId the events of the issues we have them for: the others are counted as unknown
     */
    public static History of(Collection<Issue> issues, Map<String, IssueEvents> eventsByIssueId, LocalDate today) {
        List<Day> days = new ArrayList<>(DAYS);
        for (LocalDate date = today.minusDays(DAYS - 1); !date.isAfter(today); date = date.plusDays(1)) {
            Instant start = date.atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = start.plus(1, ChronoUnit.DAYS);

            int failing = 0;
            int passing = 0;
            int unknown = 0;
            for (Issue issue : issues) {
                IssueEvents issueEvents = eventsByIssueId.get(issue.id());
                if (issueEvents == null) {
                    unknown++;
                    continue;
                }
                if (issueEvents.createdAt() != null && !issueEvents.createdAt().isBefore(end)) {
                    // the job didn't exist yet
                    continue;
                }
                if (failedDuring(issueEvents, start, end)) {
                    failing++;
                } else {
                    passing++;
                }
            }
            days.add(new Day(date, failing, passing, unknown));
        }
        return new History(days);
    }

    /**
     * The build failed during the day if the issue was open when the day started or was reopened during the day.
     */
    private static boolean failedDuring(IssueEvents issueEvents, Instant start, Instant end) {
        List<IssueEvent> events = issueEvents.events();
        // before the first event we know about, the issue was in the opposite state; without events, in the state it
        // had when we got them (not its current state, which may come from a later event we don't have yet)
        boolean open = events.isEmpty() ? issueEvents.open() : !events.get(0).reopened();
        for (IssueEvent event : events) {
            if (!event.date().isBefore(end)) {
                break;
            }
            if (event.date().isBefore(start)) {
                open = event.reopened();
            } else if (event.reopened()) {
                return true;
            }
        }
        return open;
    }

    public int height() {
        return HEIGHT;
    }

    public int max() {
        return days.stream().mapToInt(Day::total).max().orElse(0);
    }

    public boolean hasUnknown() {
        return days.stream().anyMatch(day -> day.unknown() > 0);
    }

    public int maxY() {
        return PLOT_TOP;
    }

    public int axisY() {
        return PLOT_BOTTOM;
    }

    public int tickY() {
        return HEIGHT - 4;
    }

    public List<Bar> bars() {
        int max = Math.max(max(), 1);
        double slot = 100.0 / days.size();
        List<Bar> bars = new ArrayList<>(days.size());
        for (int i = 0; i < days.size(); i++) {
            Day day = days.get(i);
            // the tops are scaled from the cumulated counts so that rounding doesn't leave gaps between segments
            int passingTop = PLOT_BOTTOM - scale(day.passing(), max);
            int failingTop = PLOT_BOTTOM - scale(day.passing() + day.failing(), max);
            int unknownTop = PLOT_BOTTOM - scale(day.total(), max);
            bars.add(new Bar(day, percent(i * slot + BAR_GAP_PERCENT / 2), percent(slot - BAR_GAP_PERCENT), List.of(
                    new Segment("passing", passingTop, PLOT_BOTTOM - passingTop),
                    new Segment("failing", failingTop, passingTop - failingTop),
                    new Segment("unknown", unknownTop, failingTop - unknownTop))));
        }
        return bars;
    }

    /**
     * A date label every week, ending with today.
     */
    public List<Tick> ticks() {
        double slot = 100.0 / days.size();
        List<Tick> ticks = new ArrayList<>();
        for (int i = days.size() - 1; i >= 0; i -= TICK_EVERY_DAYS) {
            ticks.add(0, new Tick(percent((i + 0.5) * slot), TICK_FORMATTER.format(days.get(i).date())));
        }
        return ticks;
    }

    private static int scale(int count, int max) {
        return (int) Math.round((double) count * (PLOT_BOTTOM - PLOT_TOP) / max);
    }

    private static String percent(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }
}
