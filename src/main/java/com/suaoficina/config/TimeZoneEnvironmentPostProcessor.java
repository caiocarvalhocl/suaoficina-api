package com.suaoficina.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.ConfigurableEnvironment;

import java.time.ZoneId;
import java.util.TimeZone;

@Order(ConfigDataEnvironmentPostProcessor.ORDER + 1)
public class TimeZoneEnvironmentPostProcessor implements EnvironmentPostProcessor {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        ZoneId zoneId = ZoneId.of(environment.getRequiredProperty("app.time-zone"));
        TimeZone.setDefault(TimeZone.getTimeZone(zoneId));
    }
}
