package com.gtnewhorizons.horizonqa.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizons.horizonqa.api.event.EventLog;
import com.gtnewhorizons.horizonqa.api.event.TestEvent;

/** Immutable observations captured when an assertion fails. */
public final class FailureDiagnostic {

    private static final int EVENT_LIMIT = 8;

    private final TestPos position;
    private final Details details;
    private final List<Event> recentEvents;

    /**
     * Captures the last eight recorded event types and ticks in emission order.
     *
     * @throws NullPointerException if the position, details or event log is null
     */
    public FailureDiagnostic(TestPos position, Details details, EventLog log) {
        this.position = Objects.requireNonNull(position, "position");
        this.details = Objects.requireNonNull(details, "details");
        List<TestEvent> events = Objects.requireNonNull(log, "log")
            .snapshot();
        List<Event> tail = new ArrayList<>();
        for (int i = Math.max(0, events.size() - EVENT_LIMIT); i < events.size(); i++) {
            TestEvent event = events.get(i);
            tail.add(
                new Event(
                    event.getClass()
                        .getSimpleName(),
                    event.tick()));
        }
        recentEvents = Collections.unmodifiableList(tail);
    }

    /** Test-local position after structure rotation. */
    public TestPos position() {
        return position;
    }

    /** Facts observed by the assertion independently of event recording. */
    public Details details() {
        return details;
    }

    /** Empty when no events were recorded. */
    public List<Event> recentEvents() {
        return recentEvents;
    }

    /** A recorded event's simple class name and logical tick. */
    @Desugar
    public record Event(String type, int tick) {}

    /**
     * Immutable assertion-specific values identified by a stable report code. For custom implementations,
     * the JSON reporter writes the code and common diagnostic fields only.
     */
    public interface Details {

        /** A stable, non-null identifier for this kind of failure. */
        String code();
    }

    /** Exact matching counts. The supplied label and item registry name are null when unavailable. */
    @Desugar
    public record ItemCountMismatch(String target, String item, int metadata, long expected, long actual)
        implements Details {

        @Override
        public String code() {
            return "ITEM_COUNT_MISMATCH";
        }
    }

    /** Simulated ticks spent waiting. Progress and duration are null without a recipe observation. */
    @Desugar
    public record MachineTimeout(boolean started, int elapsedTicks, Integer progressTicks, Integer durationTicks)
        implements Details {

        @Override
        public String code() {
            return started ? "MACHINE_STILL_RUNNING" : "MACHINE_NEVER_STARTED";
        }
    }
}
