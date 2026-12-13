package com.sportsplatform.analyticsservice.summary;

import com.sportsplatform.analyticsservice.projection.WorkoutEvent.Exercise;
import com.sportsplatform.analyticsservice.projection.WorkoutEvent.ExerciseSet;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SummaryWindowTest {
    private static final UUID FIRST = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID SECOND = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
    private static final Instant START = Instant.parse("2026-01-05T00:00:00Z");
    private static final Instant NEXT = Instant.parse("2026-01-12T00:00:00Z");

    @Test
    void separatesModesAndCountsEachSessionOnceEvenWhenAnExerciseRepeats() {
        var window = window("2026-01-05", "2026-01-12", "week");
        window.add(FIRST, START, new Exercise[]{
                new Exercise(null, "Press", List.of(set(8, 30, 9),
                        new ExerciseSet(10, BigDecimal.valueOf(12), "kg", "PER_DUMBBELL", null))),
                new Exercise(null, " Press ", List.of(set(2, 0, 10))),
                new Exercise(null, "press", List.of(set(1, 50, null))),
                new Exercise(SECOND, "Press", List.of(set(1, 100, null)))});
        var period = window.result().periods().getFirst();
        assertThat(period.sessions()).isEqualTo(1);
        assertThat(period.sets()).isEqualTo(5);
        assertThat(period.strength()).hasSize(4);
        var total = period.strength().getFirst();
        assertThat(total.volumeKgReps()).isEqualByComparingTo("240");
        assertThat(total.estimatedOneRepMaxKg()).isEqualByComparingTo("38");
        assertThat(total.observedSessions()).isEqualTo(1);
        assertThat(total.eligibleSessions()).isEqualTo(1);
        assertThat(total.observedSets()).isEqualTo(2);
        assertThat(total.eligibleSets()).isEqualTo(1);
        var dumbbell = period.strength().get(1);
        assertThat(dumbbell.volumeKgReps()).isEqualByComparingTo("120");
        assertThat(dumbbell.estimatedOneRepMaxKg()).isNull();
        assertThat(dumbbell.bestSingleKg()).isNull();
    }

    @Test
    void keepsFirstTiedRecordWithHistoricalNameAndFiltersEpleyCandidates() {
        var window = window("2026-01-05", "2026-01-12", "week");
        window.add(FIRST, START, new Exercise[]{new Exercise(FIRST, "A", List.of(
                set(11, 80, 10), set(3, 70, null), set(10, 70, 8), set(2, 30, 9)))});
        window.add(SECOND, START, new Exercise[]{new Exercise(FIRST, "B", List.of(
                set(12, 80, 10), set(10, 30, 10),
                new ExerciseSet(1, BigDecimal.valueOf(100), "lb", "TOTAL", BigDecimal.TEN)))});
        var strength = window.result().periods().getFirst().strength().getFirst();
        assertThat(strength.exerciseName()).isEqualTo("B");
        assertThat(strength.loadRecord()).isEqualTo(new Summary.Lift(FIRST, START, "A", 11, BigDecimal.valueOf(80)));
        assertThat(strength.bestSingleKg()).isEqualByComparingTo("45.359237");
        assertThat(strength.bestSingle().workoutId()).isEqualTo(SECOND);
        assertThat(strength.estimatedOneRepMaxKg()).isEqualByComparingTo("40");
        assertThat(strength.eligibleSets()).isEqualTo(2);
        assertThat(strength.eligibleSessions()).isEqualTo(2);
    }

    @Test
    void comparesAdjacentFullWeeksWithoutSkippingGapsOrDividingByZero() {
        var window = window("2026-01-05", "2026-02-02", "week");
        window.add(FIRST, START, exercise(set(2, 0, 10)));
        window.add(SECOND, NEXT, exercise(set(8, 30, 9)));
        window.add(UUID.randomUUID(), Instant.parse("2026-01-26T14:00:00Z"), exercise(set(8, 50, 9)));
        var periods = window.result().periods();
        assertThat(periods.getFirst().strength().getFirst().estimatedOneRepMaxKg()).isNull();
        var progress = periods.get(1).strength().getFirst().progress();
        assertThat(progress.volumeKgReps().absolute()).isEqualByComparingTo("240");
        assertThat(progress.volumeKgReps().percentage()).isNull();
        assertThat(progress.estimatedOneRepMaxKg()).isNull();
        assertThat(periods.get(2).sessions()).isNull();
        assertThat(periods.get(3).strength().getFirst().progress()).isNull();
    }

    @Test
    void comparesCalendarMonthsUsingUnroundedValuesAndExcludesPartialMonths() {
        var window = window("2025-12-30", "2026-03-15", "month");
        window.add(UUID.randomUUID(), Instant.parse("2025-12-31T23:59:59Z"), exercise(set(3, 50, 9)));
        window.add(FIRST, START, exercise(set(2, 3, 9)));
        window.add(SECOND, Instant.parse("2026-02-01T00:00:00Z"), exercise(set(2, 2, 9)));
        window.add(UUID.randomUUID(), Instant.parse("2026-03-02T00:00:00Z"), exercise(set(2, 5, 9)));
        var periods = window.result().periods();
        assertThat(periods).extracting(Summary.Period::partial).containsExactly(true, false, false, true);
        assertThat(periods.get(1).strength().getFirst().progress()).isNull();
        var progress = periods.get(2).strength().getFirst().progress();
        assertThat(progress.maxLoadKg().absolute()).isEqualByComparingTo("-1");
        assertThat(progress.estimatedOneRepMaxKg().absolute()).isEqualByComparingTo("-1.066667");
        assertThat(progress.estimatedOneRepMaxKg().percentage()).isEqualByComparingTo("-33.33");
        assertThat(periods.getLast().sessionProgress()).isNull();
    }

    @Test
    void assignsByInstantWhenTheClockFallsBackAcrossTheStartOfAMonth() {
        var window = new SummaryWindow(LocalDate.parse("2009-10-01"), LocalDate.parse("2009-12-01"),
                ZoneId.of("America/St_Johns"), "month", START);
        window.add(FIRST, Instant.parse("2009-11-01T02:29:59Z"), exercise(set(1, 50, null)));
        window.add(SECOND, Instant.parse("2009-11-01T02:45:00Z"), exercise(set(1, 50, null)));
        var summary = window.result();
        assertThat(summary.periods()).extracting(Summary.Period::sessions).containsExactly(1, 1);
        assertThat(summary.personalRecords().getFirst().loadRecord().workoutId()).isEqualTo(FIRST);
        assertThat(summary.personalRecords().getFirst().bestSingle().workoutId()).isEqualTo(FIRST);
    }

    private static SummaryWindow window(String from, String to, String bucket) {
        return new SummaryWindow(LocalDate.parse(from), LocalDate.parse(to), ZoneId.of("UTC"),
                bucket, Instant.parse("2026-06-01T00:00:00Z"));
    }

    private static Exercise[] exercise(ExerciseSet set) {
        return new Exercise[]{new Exercise(null, "Press", List.of(set))};
    }

    private static ExerciseSet set(int reps, int weight, Integer rpe) {
        return new ExerciseSet(reps, BigDecimal.valueOf(weight), "kg", "TOTAL",
                rpe == null ? null : BigDecimal.valueOf(rpe));
    }
}
