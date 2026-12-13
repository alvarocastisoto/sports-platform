package com.sportsplatform.analyticsservice.summary;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record Summary(String zone, String bucket, List<Period> periods, List<PersonalRecord> personalRecords) {
    public record PersonalRecord(UUID exerciseId, String exerciseName, String weightMode, Lift loadRecord,
                                 Lift bestSingle) {}


    public record Period(LocalDate from, LocalDate to, boolean partial, Integer sessions, Integer sets,
                         Change sessionProgress, Change setProgress, List<Strength> strength, Void running) {}

    public record Strength(UUID exerciseId, String exerciseName, String weightMode,
                           BigDecimal volumeKgReps, BigDecimal estimatedOneRepMaxKg, BigDecimal bestSingleKg,
                           BigDecimal maxLoadKg, Lift loadRecord, Lift bestSingle,
                           int observedSets, int eligibleSets, int observedSessions, int eligibleSessions,
                           Progress progress) {}

    public record Lift(UUID workoutId, Instant performedAt, String exerciseName, int repetitions, BigDecimal kg) {}

    public record Progress(Change volumeKgReps, Change estimatedOneRepMaxKg, Change bestSingleKg,
                           Change maxLoadKg, Change observedSets, Change observedSessions) {}

    public record Change(BigDecimal absolute, BigDecimal percentage) {}
}
