package com.gtnewhorizons.horizonqa.api.client;

import java.awt.Rectangle;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * One observation of a real GUI element for clicking or scrolling. Discovery and hit testing belong to the GUI
 * integration. Supply top-left-origin coordinates in the active GuiScreen's scaled width and height, after applying any
 * layout transform and parent clipping. HQA positions the pointer at the center of the visible intersection. For the
 * main window it converts each coordinate to a display pixel by rounding the scaled value up, reversing the Y axis
 * first ({@code screen.height - 1 - y}) for LWJGL's bottom-left origin.
 * Return a fresh observation from the resolver passed to
 * {@link ClientWindow#click(int, ClientTarget)}
 */
public final class ClickTarget {

    final Object identity;
    final Rectangle bounds;
    private final BooleanSupplier ready;

    /**
     * @param identity      stable identity compared with {@link Objects#equals(Object, Object)}, such as a live widget
     *                      or a domain key. Do not allocate a new identity on every observation
     * @param visibleBounds current visible hit area in active {@code GuiScreen} coordinates, copied on construction.
     *                      Apply parent clipping before constructing the target. Horizon also clips to the screen
     * @param ready         checks that the GUI's actual hit test accepts the positioned pointer for this element.
     *                      Called on the client thread after a completed frame. It must not perform the click
     */
    public ClickTarget(Object identity, Rectangle visibleBounds, BooleanSupplier ready) {
        this.identity = Objects.requireNonNull(identity, "identity");
        bounds = new Rectangle(Objects.requireNonNull(visibleBounds, "visibleBounds"));
        this.ready = Objects.requireNonNull(ready, "ready");
    }

    /** Returns the stable widget identity or domain key used between observations */
    public Object identity() {
        return identity;
    }

    /** Returns a copy of the observed bounds in the active screen's scaled coordinates */
    public Rectangle visibleBounds() {
        return new Rectangle(bounds);
    }

    /** Checks the GUI's hit test at the positioned pointer. Call on the client thread after a rendered frame */
    public boolean isReady() {
        return ready.getAsBoolean();
    }
}
