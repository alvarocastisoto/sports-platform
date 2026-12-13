package com.sportsplatform.analyticsservice.summary;

import com.sportsplatform.analyticsservice.projection.WorkoutEvent.ExerciseSet;
import com.sportsplatform.analyticsservice.summary.Summary.Change;
import com.sportsplatform.analyticsservice.summary.Summary.Lift;
import com.sportsplatform.analyticsservice.summary.Summary.Progress;
import com.sportsplatform.analyticsservice.summary.Summary.Strength;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

import static java.math.BigDecimal.valueOf;

final class StrengthMetrics {
    record Key(UUID exerciseId, String freeName, String mode) {}

    private static final BigDecimal KG_PER_LB = new BigDecimal("0.45359237");
    private static final BigDecimal EPLEY_DIVISOR = valueOf(30);
    private final Key key;
    private String name;
    private BigDecimal volume = BigDecimal.ZERO;
    private BigDecimal epleyNumerator;
    private Lift maximum;
    private Lift single;
    private int sets;
    private int eligibleSets;
    private int sessions;
    private int eligibleSessions;
    private UUID lastWorkout;
    private UUID lastEligibleWorkout;

    StrengthMetrics(Key key) {
        this.key = key;
    }

    // Rows arrive in performed_at, workout_id order. Keeping the first tie also preserves set order.
    void add(UUID id, Instant at, String exerciseName, ExerciseSet set) {
        name = exerciseName;
        if (!id.equals(lastWorkout)) {
            sessions++;
            lastWorkout = id;
        }
        sets++;
        BigDecimal kg = "lb".equals(set.weightUnit()) ? set.weight().multiply(KG_PER_LB) : set.weight();
        int reps = set.repetitions();
        volume = volume.add(kg.multiply(valueOf(reps)));
        if (maximum == null || kg.compareTo(maximum.kg()) > 0) {
            maximum = new Lift(id, at, name, reps, kg);
        }
        if (reps == 1 && (single == null || kg.compareTo(single.kg()) > 0)) {
            single = new Lift(id, at, name, reps, kg);
        }
        if (reps < 2 || reps > 10 || kg.signum() <= 0 || set.rpe() == null
                || set.rpe().compareTo(valueOf(9)) < 0 || set.rpe().compareTo(BigDecimal.TEN) > 0) {
            return;
        }
        eligibleSets++;
        if (!id.equals(lastEligibleWorkout)) {
            eligibleSessions++;
            lastEligibleWorkout = id;
        }
        BigDecimal numerator = kg.multiply(valueOf(30 + reps));
        epleyNumerator = epleyNumerator == null ? numerator : epleyNumerator.max(numerator);
    }

    Strength result(StrengthMetrics previous) {
        Progress progress = previous == null ? null : new Progress(
                change(volume, previous.volume),
                change(epleyNumerator, previous.epleyNumerator, EPLEY_DIVISOR),
                change(singleKg(), previous.singleKg()),
                change(maximum.kg(), previous.maximum.kg()),
                change(sets, previous.sets), change(sessions, previous.sessions));
        return new Strength(key.exerciseId(), name, key.mode(), volume,
                epleyNumerator == null ? null : estimate(epleyNumerator), singleKg(), maximum.kg(),
                maximum, single, sets, eligibleSets, sessions, eligibleSessions, progress);
    }

    private BigDecimal singleKg() {
        return single == null ? null : single.kg();
    }

    private static BigDecimal estimate(BigDecimal numerator) {
        return numerator.divide(EPLEY_DIVISOR, 6, RoundingMode.HALF_UP);
    }

    static Change change(int current, int previous) {
        return change(valueOf(current), valueOf(previous));
    }

    private static Change change(BigDecimal current, BigDecimal previous) {
        return change(current, previous, BigDecimal.ONE);
    }

    private static Change change(BigDecimal current, BigDecimal previous, BigDecimal divisor) {
        if (current == null || previous == null) {
            return null;
        }
        BigDecimal delta = current.subtract(previous);
        BigDecimal percentage = previous.signum() == 0 ? null
                : delta.movePointRight(2).divide(previous, 2, RoundingMode.HALF_UP);
        return new Change(divisor.equals(BigDecimal.ONE) ? delta : estimate(delta), percentage);
    }
}
