package com.gtnewhorizons.horizonqa.api;

public class GameTestAssertException extends AssertionError {

    private final int x;
    private final int y;
    private final int z;
    private final boolean hasPosition;
    private final transient FailureDiagnostic diagnostic;

    public GameTestAssertException(String message, int x, int y, int z) {
        super(message);
        this.x = x;
        this.y = y;
        this.z = z;
        this.hasPosition = false;
        this.diagnostic = null;
    }

    public GameTestAssertException(String message, TestPos pos) {
        this(message, pos, null);
    }

    /** Associates test-local assertion facts with the world position used to mark the failure. */
    public GameTestAssertException(String message, TestPos pos, FailureDiagnostic diagnostic) {
        super(message);
        this.x = pos.x();
        this.y = pos.y();
        this.z = pos.z();
        this.hasPosition = true;
        this.diagnostic = diagnostic;
    }

    /**
     * Structured facts used by the status JSON reporter. Returns null for an uninstrumented
     * assertion or after Java deserialization.
     */
    public FailureDiagnostic diagnostic() {
        return diagnostic;
    }

    public boolean hasPosition() {
        return hasPosition;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getZ() {
        return z;
    }

    public TestPos getPos() {
        return new TestPos(x, y, z);
    }
}
