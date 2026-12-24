package com.muhurdar.job;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Lets the jobs of this package run at their times. */
@Configuration
@EnableScheduling
public class SchedulingConfig {}
