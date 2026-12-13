package com.sportsplatform.trainingservice;

import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RunDetailTest {
    @Test
    void calculatesSeparateFractionalPacesWithoutOverflow() {
        var run = RunDetail.from(UUID.randomUUID(), 1, OffsetDateTime.now(), 4000, 10_000_001, 999);
        assertEquals(2_500_000.25, run.elapsedPaceSecondsPerKm());
        assertEquals(249.75, run.movingPaceSecondsPerKm());
    }

    @Test
    void preservesAbsentMovingTimeAndPace() {
        var run = RunDetail.from(UUID.randomUUID(), 1, OffsetDateTime.now(), 3000, 1080, null);
        assertEquals(360, run.elapsedPaceSecondsPerKm());
        assertNull(run.movingSeconds());
        assertNull(run.movingPaceSecondsPerKm());
    }
}
