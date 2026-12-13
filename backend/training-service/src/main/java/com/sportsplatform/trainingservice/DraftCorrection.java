package com.sportsplatform.trainingservice;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

// El borrador permanece en el dispositivo. Cada petición señala un único destino.
record DraftCorrection(int exerciseNumber, Integer setNumber, String exerciseName, UUID exerciseId,
                       Integer repetitions, BigDecimal weight, WeightUnit weightUnit) {
    private static final Pattern COMMAND = Pattern.compile("(?iu)^(?:cambia|corrige)\\b");
    private static final Pattern TARGET = Pattern.compile(
            "(?iu)(?:cambia|corrige) (?:el )?ejercicio ([1-9]\\d{0,2})(?:,? (?:la )?serie ([1-9]\\d{0,2}))? (?:a|por) (.+)");
    private static final Pattern NAME = Pattern.compile("(?iu)[\\p{L}][\\p{L}\\p{M} ()'/-]{0,199}");
    private static final Pattern EXTRA_DATA = Pattern.compile(
            "(?iu)\\b(?:kg|lb|reps|repeticiones|serie|rpe|cambia|corrige)\\b");
    private static final Pattern REPS = Pattern.compile("(?iu)([1-9]\\d{0,9}) (?:reps|repeticiones|repetición)");
    private static final Pattern LOAD = Pattern.compile("(?i)(\\d{1,7}(?:[.,]\\d{1,3})?) *(kg|lb)");

    static boolean matches(String text) {
        return COMMAND.matcher(text.stripLeading()).find();
    }

    static WorkoutPreview parse(String text) {
        String command = text.strip();
        if (text.length() > 300 || text.matches("(?s).*\\R.*")) return invalid();
        var target = TARGET.matcher(command.replaceAll("(?U)\\s+", " ").replaceFirst("\\.$", ""));
        if (!target.matches()) return invalid();
        int exercise = Integer.parseInt(target.group(1));
        if (exercise > 100) return invalid();
        String value = target.group(3);
        if (target.group(2) == null) {
            if (!NAME.matcher(value).matches() || EXTRA_DATA.matcher(value).find()) {
                return invalid();
            }
            return preview(new DraftCorrection(exercise, null, value, null, null, null, null));
        }
        int set = Integer.parseInt(target.group(2));
        if (set > 100) return invalid();
        var reps = REPS.matcher(value);
        if (reps.matches()) {
            long count = Long.parseLong(reps.group(1));
            if (count > Integer.MAX_VALUE) return invalid();
            return preview(new DraftCorrection(exercise, set, null, null, (int) count, null, null));
        }
        var load = LOAD.matcher(value);
        if (!load.matches()) return invalid();
        BigDecimal weight = new BigDecimal(load.group(1).replace(',', '.'));
        WeightUnit unit = WeightUnit.valueOf(load.group(2).toLowerCase(Locale.ROOT));
        return preview(new DraftCorrection(exercise, set, null, null, null, weight, unit));
    }

    DraftCorrection withId(UUID id) {
        return new DraftCorrection(exerciseNumber, setNumber, exerciseName, id, repetitions, weight, weightUnit);
    }

    private static WorkoutPreview preview(DraftCorrection correction) {
        return new WorkoutPreview(List.of(), List.of(), correction, List.of());
    }

    private static WorkoutPreview invalid() {
        return new WorkoutPreview(List.of(), List.of(new PreviewIssue(1,
                "Indica una sola corrección, por ejemplo «Cambia ejercicio 1 por Remo» o «Corrige ejercicio 1 serie 2 a 8 repeticiones» o «… a 20 kg».")));
    }
}
