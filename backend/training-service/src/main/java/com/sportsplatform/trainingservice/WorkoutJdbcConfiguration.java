package com.sportsplatform.trainingservice;

import javax.sql.DataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration
class WorkoutJdbcConfiguration {
    @Bean
    JdbcClient workoutJdbcClient(DataSource dataSource) { return JdbcClient.create(dataSource); }
}

