package dev.portfolio.resourcebooking.shared.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Enables {@code @Scheduled} jobs. A job is disabled by setting its cron property to "-". */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SchedulingConfig {}
