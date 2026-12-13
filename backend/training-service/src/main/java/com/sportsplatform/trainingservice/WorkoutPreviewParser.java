package com.sportsplatform.trainingservice;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
final class WorkoutPreviewParser {
    private static final int MAX_LINES = 100;
    private static final int MAX_NAME_LENGTH = 200;
    private static final int MAX_LINE_LENGTH = 300;
    private static final String NAME = "(?<name>[^:\\r\\n]{1,200}?)";
    private static final String SET_COUNTS = "(?<series>\\d{1,3})\\s*[x×]\\s*(?<reps>\\d{1,10})";
    private static final String WEIGHT_AND_MODE =
            "(?<weight>\\d{1,7}(?:[.,]\\d{1,3})?)\\s*(?<unit>kg|lb)\\s+(?<mode>total|por\\s+mancuerna|per\\s+dumbbell)(?:\\s+rpe\\s+(?<rpe>\\d{1,2}(?:[.,]\\d)?))?\\s*$";
    private static final Pattern COLON_LINE = Pattern.compile(
            "^\\s*" + NAME + "\\s*:\\s*" + SET_COUNTS + "\\s*@\\s*" + WEIGHT_AND_MODE,
            Pattern.CASE_INSENSITIVE);
    private static final Pattern COMPACT_LINE = Pattern.compile(
            "^\\s*" + NAME + "\\s+" + SET_COUNTS + "(?:\\s*@\\s*|\\s+)" + WEIGHT_AND_MODE,
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SET_MARKER = Pattern.compile("(?:^|\\s)\\d+\\s*[x×]\\s*\\d+", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNIT = Pattern.compile("(?i)\\b(?:kg|lb)\\b");
    private static final Pattern MODE = Pattern.compile("(?i)\\b(?:total|por\\s+mancuerna|per\\s+dumbbell)\\b");

    WorkoutPreview parse(String text) {
        if (text.isBlank()) {
            return new WorkoutPreview(List.of(), List.of(new PreviewIssue(1, "Escribe al menos una línea para previsualizar.")));
        }
        String[] lines = text.split("\\R", -1);
        List<ExerciseInput> exercises = new ArrayList<>();
        List<PreviewIssue> issues = new ArrayList<>();
        int linesToRead = Math.min(lines.length, MAX_LINES);
        for (int index = 0; index < linesToRead; index++) {
            String line = lines[index];
            if (line.isBlank()) continue;
            ParseResult result = parseLine(line);
            if (result.exercise() != null) exercises.add(result.exercise());
            if (result.issue() != null) issues.add(new PreviewIssue(index + 1, result.issue()));
        }
        if (lines.length > MAX_LINES) {
            issues.add(new PreviewIssue(MAX_LINES + 1, "La vista previa admite como máximo 100 líneas."));
        }
        return new WorkoutPreview(List.copyOf(exercises), List.copyOf(issues));
    }

    private ParseResult parseLine(String line) {
        if (line.length() > MAX_LINE_LENGTH) {
            return ParseResult.issue("La línea supera la longitud admitida; reduce el nombre o el texto.");
        }
        boolean hasColon = line.indexOf(':') >= 0;
        Matcher matcher = (hasColon ? COLON_LINE : COMPACT_LINE).matcher(line);
        if (!matcher.matches()) return ParseResult.issue(diagnose(line));

        String name = matcher.group("name").trim();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            return ParseResult.issue("El nombre del ejercicio debe tener entre 1 y 200 caracteres.");
        }
        if (SET_MARKER.matcher(name).find()) {
            return ParseResult.issue("La línea es ambigua: separa el nombre del ejercicio de las series con dos puntos.");
        }

        int series;
        int repetitions;
        try {
            series = Integer.parseInt(matcher.group("series"));
            repetitions = Integer.parseInt(matcher.group("reps"));
        } catch (NumberFormatException exception) {
            return ParseResult.issue("Las series y repeticiones deben ser números enteros válidos.");
        }
        if (series < 1 || series > 100) return ParseResult.issue("Las series deben estar entre 1 y 100.");
        if (repetitions < 1) return ParseResult.issue("Las repeticiones deben ser positivas.");

        BigDecimal weight = decimal(matcher.group("weight"));
        BigDecimal rpe = matcher.group("rpe") == null ? null : decimal(matcher.group("rpe"));
        if (rpe != null && (rpe.compareTo(BigDecimal.ONE) < 0 || rpe.compareTo(BigDecimal.TEN) > 0)) {
            return ParseResult.issue("El RPE debe estar entre 1 y 10.");
        }
        WeightUnit unit = WeightUnit.valueOf(matcher.group("unit").toLowerCase(Locale.ROOT));
        String normalizedMode = matcher.group("mode").toLowerCase(Locale.ROOT);
        WeightMode mode = normalizedMode.equals("total") ? WeightMode.TOTAL : WeightMode.PER_DUMBBELL;
        List<SetInput> sets = new ArrayList<>(series);
        for (int index = 0; index < series; index++) {
            sets.add(new SetInput(repetitions, weight, unit, mode, rpe));
        }
        return ParseResult.exercise(new ExerciseInput(null, name, List.copyOf(sets)));
    }

    private String diagnose(String line) {
        if (!SET_MARKER.matcher(line).find()) return "No se reconoce la línea; usa Nombre: series×repeticiones @ peso kg total.";
        if (!UNIT.matcher(line).find()) return "Falta indicar kg o lb; la unidad no se presupone.";
        if (!MODE.matcher(line).find()) return "Falta indicar si el peso es total o por mancuerna.";
        return "La línea contiene un dato inválido o texto adicional; revisa el formato completo.";
    }

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value.replace(',', '.'));
    }

    private record ParseResult(ExerciseInput exercise, String issue) {
        static ParseResult exercise(ExerciseInput exercise) { return new ParseResult(exercise, null); }
        static ParseResult issue(String issue) { return new ParseResult(null, issue); }
    }
}
