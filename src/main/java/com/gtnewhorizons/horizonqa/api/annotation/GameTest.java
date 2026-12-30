package com.gtnewhorizons.horizonqa.api.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a public static test method with signature {@code void testName(GameTestHelper helper)}. A method
 * annotated with {@link MethodSource} may declare supplied parameters after {@code GameTestHelper}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface GameTest {

    /** Structure template name (resolved relative to holder namespace / prefix). */
    String template() default "";

    /** Number of full server ticks the test may observe before timing out after the final END phase. */
    int timeoutTicks() default 100;

    /** Global group for reported runs. Interactive runs bypass {@link BeforeBatch} and {@link AfterBatch}. */
    String batch() default "";

    /** If false, failures and timeouts count as JUnit skips. Infrastructure errors still fail the run. */
    boolean required() default true;

    /**
     * Structure rotation: 0 = none, 1 = 90° clockwise, 2 = 180°, 3 = 270° clockwise (Y axis), matching
     * Minecraft structure placement conventions.
     */
    int rotation() default 0;
}
