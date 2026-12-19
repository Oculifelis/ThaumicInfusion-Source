package com.thaumaturgicinfusion.test;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a test method; {@link TITestMod} registers each one as a function test with this structure and time limit. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface GameTest {
    String template();

    int timeoutTicks() default 100;
}
