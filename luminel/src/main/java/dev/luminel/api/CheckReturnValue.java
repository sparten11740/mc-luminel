package dev.luminel.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a type whose methods give a new value rather than change it, so a call whose result is dropped does nothing:
 * {@code light.reach(9);} leaves {@code light} as it was. Error Prone and IntelliJ warn of such calls.
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface CheckReturnValue {
}
