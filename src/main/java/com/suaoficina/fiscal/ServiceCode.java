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
@Pattern(regexp = ServiceCode.REGEXP)
@ReportAsSingleViolation
public @interface ServiceCode {
    String REGEXP = "[0-9]{2}[.][0-9]{2}";

    String message() default "Código de serviço deve ter o formato NN.NN";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
