package com.sportsplatform.analyticsservice.projection;

import java.time.Duration;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Bean;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.CommonContainerStoppingErrorHandler;
import org.springframework.stereotype.Component;

@Component
class WorkoutListener {
    private final WorkoutProjection projection;
    private final RetryTemplate retries = new RetryTemplate(RetryPolicy.builder()
            .maxRetries(2).delay(Duration.ofMillis(500)).build());

    WorkoutListener(WorkoutProjection projection) {
        this.projection = projection;
    }

    @KafkaListener(id = "workoutProjectionListener", idIsGroup = false, topics = "training.workouts.v1")
    void listen(ConsumerRecord<String, byte[]> record) {
        try {
            retries.execute(() -> {
                projection.consume(record);
                return null;
            });
        } catch (RetryException exhausted) {
            // Evitar que el registro o los parámetros SQL terminen en el log del contenedor.
            throw new IllegalStateException("Workout projection failed at partition " + record.partition()
                    + ", offset " + record.offset());
        }
    }

    @Bean
    CommonContainerStoppingErrorHandler stopWithoutCommittingFailedRecord() {
        return new CommonContainerStoppingErrorHandler();
    }
}
