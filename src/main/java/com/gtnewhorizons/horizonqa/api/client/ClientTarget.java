package com.gtnewhorizons.horizonqa.api.client;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

/** A reusable description and live lookup. Creating a target never queries or captures the current GUI */
public final class ClientTarget {

    final String description;
    final Function<ClientWindow, ClickTarget> resolver;

    private ClientTarget(String description, Function<ClientWindow, ClickTarget> resolver) {
        this.description = Objects.requireNonNull(description, "description");
        this.resolver = Objects.requireNonNull(resolver, "resolver");
    }

    /**
     * Describes a target whose resolver observes the selected window on the client thread during execution.
     * Return null while unavailable, or throw when ambiguous. Each observation retains the existing
     * {@link ClickTarget} identity, visible-bounds and hit-test contract
     */
    public static ClientTarget of(String description, Function<ClientWindow, ClickTarget> resolver) {
        return new ClientTarget(description, resolver);
    }

    /**
     * Describes a single GUI coordinate, resolved again as the screen changes.
     * Return null while unavailable. Readiness is checked after the pointer has rendered at that coordinate.
     */
    public static ClientTarget point(String description, Function<ClientWindow, Point> location,
        Predicate<ClientWindow> ready) {
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(ready, "ready");
        Object identity = new Object();
        return of(description, window -> {
            Point point = location.apply(window);
            return point == null ? null
                : new ClickTarget(identity, new Rectangle(point.x, point.y, 1, 1), () -> ready.test(window));
        });
    }
}
