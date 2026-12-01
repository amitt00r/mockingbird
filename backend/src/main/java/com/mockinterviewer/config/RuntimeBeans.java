package com.mockinterviewer.config;

import java.time.Clock;
import java.util.Random;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The clock and the source of randomness as beans, so classes take them through their constructor like any other
 * dependency and tests can pass fixed ones.
 */
@Configuration
public class RuntimeBeans
{

    @Bean
    public Clock clock()
    {
        return Clock.systemUTC();
    }

    @Bean
    public Random random()
    {
        return new Random();
    }
}
