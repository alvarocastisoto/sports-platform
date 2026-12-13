package com.sportsplatform.analyticsservice.summary;

import com.sportsplatform.analyticsservice.projection.WorkoutEvent.Exercise;
import com.sportsplatform.analyticsservice.summary.StrengthMetrics.Key;
import com.sportsplatform.analyticsservice.summary.Summary.Lift;
import com.sportsplatform.analyticsservice.summary.Summary.Period;
import com.sportsplatform.analyticsservice.summary.Summary.PersonalRecord;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class SummaryWindow {
    private final ZoneId zone;
    private final String bucket;
    private final List<Bucket> periods = new ArrayList<>();
    private int index;

    SummaryWindow(LocalDate from, LocalDate to, ZoneId zone, String bucket, Instant now) {
        this.zone = zone;
        this.bucket = bucket;
        boolean weekly = bucket.equals("week");
        LocalDate start = weekly ? from.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                : from.withDayOfMonth(1);
        while (start.isBefore(to)) {
            LocalDate end = weekly ? start.plusWeeks(1) : start.plusMonths(1);
            boolean partial = start.isBefore(from) || end.isAfter(to) || end.atStartOfDay(zone).toInstant().isAfter(now);
            periods.add(new Bucket(start.isBefore(from) ? from : start, end.isAfter(to) ? to : end, partial));
            start = end;
        }
    }

    void add(UUID id, Instant at, Exercise[] exercises) {
        // Some historical DST overlaps cross midnight and repeat part of the previous date.
        while (!at.isBefore(periods.get(index).to.atStartOfDay(zone).toInstant())) {
            index++;
        }
        Bucket period = periods.get(index);
        period.sessions++;
        for (var exercise : exercises) {
            String freeName = exercise.exerciseId() == null ? exercise.exerciseName().strip() : null;
            for (var set : exercise.sets()) {
                period.sets++;
                Key key = new Key(exercise.exerciseId(), freeName, set.weightMode());
                period.metrics.computeIfAbsent(key, StrengthMetrics::new)
                        .add(id, at, exercise.exerciseName(), set);
            }
        }
    }

    Summary result() {
        var results = new ArrayList<Period>();
        Map<Key, PersonalRecord> records = new LinkedHashMap<>();
        Bucket previous = null;
        for (var period : periods) {
            Period result = period.result(previous);
            results.add(result);
            if (result.strength() != null) {
                for (var metric : result.strength()) {
                    String freeName = metric.exerciseId() == null ? metric.exerciseName().strip() : null;
                    var key = new Key(metric.exerciseId(), freeName, metric.weightMode());
                    PersonalRecord prior = records.get(key);
                    records.put(key, new PersonalRecord(key.exerciseId(), metric.exerciseName(), key.mode(),
                            higher(prior == null ? null : prior.loadRecord(), metric.loadRecord()),
                            higher(prior == null ? null : prior.bestSingle(), metric.bestSingle())));
                }
            }
            previous = period.partial || period.sessions == 0 ? null : period;
        }
        return new Summary(zone.getId(), bucket, results, List.copyOf(records.values()));
    }

    private static Lift higher(Lift prior, Lift current) {
        if (prior == null || current != null && current.kg().compareTo(prior.kg()) > 0) {
            return current;
        }
        return prior;
    }

    private static final class Bucket {
        private final LocalDate from;
        private final LocalDate to;
        private final boolean partial;
        private final Map<Key, StrengthMetrics> metrics = new LinkedHashMap<>();
        private int sessions;
        private int sets;

        Bucket(LocalDate from, LocalDate to, boolean partial) {
            this.from = from;
            this.to = to;
            this.partial = partial;
        }

        Period result(Bucket previous) {
            if (sessions == 0) {
                return new Period(from, to, partial, null, null, null, null, null, null);
            }
            boolean compare = !partial && previous != null;
            var strength = metrics.entrySet().stream()
                    .map(entry -> entry.getValue().result(compare ? previous.metrics.get(entry.getKey()) : null))
                    .toList();
            return new Period(from, to, partial, sessions, sets,
                    compare ? StrengthMetrics.change(sessions, previous.sessions) : null,
                    compare ? StrengthMetrics.change(sets, previous.sets) : null, strength, null);
        }
    }
}
