package com.suaoficina.fiscal;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.Pattern;

import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import static java.lang.annotation.ElementType.*;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

@Target({FIELD, METHOD, PARAMETER, ANNOTATION_TYPE, TYPE_USE})
@Retention(RUNTIME)
@Constraint(validatedBy = {})
@Pattern(regexp = StateRegistration.REGEXP)
@ReportAsSingleViolation
public @interface StateRegistration {
    String REGEXP = "[0-9]{2,14}|ISENTO";

    String message() default "IE deve ter de 2 a 14 dígitos ou ser ISENTO";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
