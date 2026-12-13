package com.sportsplatform.trainingservice;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
final class WorkoutPreviewParser {
    private static final int MAX_LINES = 100;
    private static final int MAX_EXERCISES = 100;
    private static final int MAX_SETS = 100;
    private static final int MAX_NAME_LENGTH = 200;
    private static final int MAX_LINE_LENGTH = 300;
    private static final String MISSING_MODE = "Falta indicar si el peso es total o por mancuerna.";
    private static final String INVALID_FORMAT =
            "La línea contiene un dato inválido o texto adicional; revisa el formato completo.";
    private static final Pattern SET_START = Pattern.compile(
            "(?i)\\s+(?=[+-]?[.,]?\\d+\\s*(?:[x×/]|con\\b))");
    private static final Pattern MISPLACED_DATA = Pattern.compile(
            "(?i)@|\\d\\s*[x×/]|\\b(?:kg|lb|rpe)\\b|\\d(?:kg|lb)\\b");
    private static final Pattern INCOMPLETE_PREFIX = Pattern.compile("(?i)\\b(?:x|y)$|[×/+−-]$|\\d[.,]$");
    private static final Pattern PER_SIDE = Pattern.compile("(?i)\\bpor\\s+lado\\b");
    private static final Pattern UNIT = Pattern.compile("(?i)(?:kg|lb)\\b");
    private static final Pattern GROUP_SEPARATOR = Pattern.compile("(?i)\\s+y\\s+");
    private static final String SUFFIX = "\\s*(?<unit>kg|lb)"
            + "(?:\\s+(?<mode>total|por\\s+mancuerna|per\\s+dumbbell))?"
            + "(?:\\s+rpe\\s+(?<rpe>\\d{1,2}(?:[.,]\\d)?))?";
    private static final String LOAD = "(?<weight>\\d{1,7}(?:[.,]\\d{1,3})?)" + SUFFIX;
    private static final String COUNTS = "(?<series>\\d{1,3})\\s*[x×]\\s*(?<reps>\\d{1,10})";
    private static final Pattern EXPLICIT = Pattern.compile("(?i)" + COUNTS + "\\s*@\\s*" + LOAD);
    private static final Pattern GROUP = Pattern.compile("(?i)(?:"
            + COUNTS + "(?:\\s*@\\s*|\\s+(?:con\\s+)?)"
            + "|(?<list>\\d{1,10}(?:\\s*/\\s*\\d{1,10})*)\\s+con\\s+)" + LOAD);
    // Solo entre grupos. Una carga de tres cifras podría ocultar un separador omitido (3x840).
    private static final Pattern SHORTHAND = Pattern.compile(
            "(?i)(?<reps>\\d{1,10})\\s*[x×]\\s*(?<weight>\\d{1,2}(?:[.,]\\d{1,3})?)" + SUFFIX);

    WorkoutPreview parse(String text) {
        if (DraftCorrection.matches(text)) return DraftCorrection.parse(text);
        String[] lines = text.split("\\R", MAX_LINES + 1);
        List<ExerciseInput> exercises = new ArrayList<>();
        List<PreviewIssue> issues = new ArrayList<>();
        for (int index = 0; index < Math.min(lines.length, MAX_LINES); index++) {
            String line = lines[index];
            if (line.length() > MAX_LINE_LENGTH) {
                issues.add(new PreviewIssue(index + 1, "La línea supera la longitud admitida; reduce el nombre o el texto."));
                continue;
            }
            for (String expression : line.split(";")) {
                if (expression.isBlank()) continue;
                if (exercises.size() >= MAX_EXERCISES) {
                    issues.add(new PreviewIssue(index + 1, "La vista previa admite como máximo 100 ejercicios."));
                    return new WorkoutPreview(List.copyOf(exercises), List.copyOf(issues));
                }
                ParseResult result = parseExpression(expression.strip());
                if (result.exercise() != null) exercises.add(result.exercise());
                else issues.add(new PreviewIssue(index + 1, result.issue()));
            }
        }
        if (lines.length > MAX_LINES) {
            issues.add(new PreviewIssue(MAX_LINES + 1, "La vista previa admite como máximo 100 líneas."));
        }
        if (exercises.isEmpty() && issues.isEmpty()) {
            issues.add(new PreviewIssue(1, "Escribe al menos una línea para previsualizar."));
        }
        return new WorkoutPreview(List.copyOf(exercises), List.copyOf(issues));
    }

    private ParseResult parseExpression(String expression) {
        if (DraftCorrection.matches(expression)) {
            return ParseResult.issue("Aplica las correcciones por separado de los ejercicios nuevos.");
        }
        if (PER_SIDE.matcher(expression).find()) {
            return ParseResult.issue("El peso por lado es ambiguo. Indica el peso total real con su unidad.");
        }
        int colon = expression.indexOf(':');
        Matcher start = SET_START.matcher(expression);
        if (colon < 0 && !start.find()) {
            return ParseResult.issue("Indica el nombre, las repeticiones y la carga, por ejemplo Remo 3x8 con 40 kg total.");
        }
        int boundary = colon >= 0 ? colon : start.start();
        String name = expression.substring(0, boundary).strip();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            return ParseResult.issue("El nombre del ejercicio debe tener entre 1 y 200 caracteres.");
        }
        if (name.codePoints().noneMatch(Character::isLetter) || MISPLACED_DATA.matcher(name).find()
                || (colon < 0 && INCOMPLETE_PREFIX.matcher(name).find())) {
            return ParseResult.issue(INVALID_FORMAT);
        }

        String body = expression.substring(boundary + 1).strip();
        if (body.endsWith(".")) body = body.substring(0, body.length() - 1).stripTrailing();
        String[] groups = GROUP_SEPARATOR.split(body, -1);
        List<Matcher> matches = new ArrayList<>();
        for (String group : groups) {
            Matcher match = (colon >= 0 ? EXPLICIT : GROUP).matcher(group);
            if (match.matches()) {
                matches.add(match);
                continue;
            }
            Matcher shorthand = SHORTHAND.matcher(group);
            if (colon < 0 && groups.length > 1 && shorthand.matches()) {
                matches.add(shorthand);
                continue;
            }
            if (!UNIT.matcher(group).find()) {
                return ParseResult.issue("Falta indicar kg o lb; la unidad no se presupone.");
            }
            return ParseResult.issue(INVALID_FORMAT);
        }
        // Un número suelto antes de una lista podría ser otra repetición sin separador.
        if (colon < 0 && Character.isDigit(name.charAt(name.length() - 1))
                && (matches.getFirst().pattern() == SHORTHAND || matches.getFirst().group("series") == null)) {
            return ParseResult.issue("Separa las repeticiones con / o delimita el nombre con dos puntos.");
        }
        return expand(name, matches);
    }

    private ParseResult expand(String name, List<Matcher> groups) {
        String finalMode = groups.getLast().group("mode");
        if (finalMode == null) return ParseResult.issue(MISSING_MODE);
        boolean commonMode = groups.stream().filter(group -> group.group("mode") != null).count() == 1;
        List<SetInput> sets = new ArrayList<>();
        for (Matcher group : groups) {
            String mode = commonMode ? finalMode : group.group("mode");
            if (mode == null) return ParseResult.issue(MISSING_MODE);
            BigDecimal weight = decimal(group.group("weight"));
            BigDecimal rpe = group.group("rpe") == null ? null : decimal(group.group("rpe"));
            if (rpe != null && (rpe.compareTo(BigDecimal.ONE) < 0 || rpe.compareTo(BigDecimal.TEN) > 0)) {
                return ParseResult.issue("El RPE debe estar entre 1 y 10.");
            }
            WeightUnit unit = WeightUnit.valueOf(group.group("unit").toLowerCase(Locale.ROOT));
            WeightMode weightMode = mode.equalsIgnoreCase("total") ? WeightMode.TOTAL : WeightMode.PER_DUMBBELL;
            List<String> repetitions = repetitions(group);
            if (repetitions.isEmpty() || sets.size() + repetitions.size() > MAX_SETS) {
                return ParseResult.issue("Las series deben estar entre 1 y 100.");
            }
            for (String value : repetitions) {
                long reps = Long.parseLong(value);
                if (reps < 1 || reps > Integer.MAX_VALUE) {
                    return ParseResult.issue("Las repeticiones deben ser números enteros positivos válidos.");
                }
                sets.add(new SetInput((int) reps, weight, unit, weightMode, rpe));
            }
        }
        return ParseResult.exercise(new ExerciseInput(null, name, List.copyOf(sets)));
    }

    private static List<String> repetitions(Matcher group) {
        if (group.pattern() == SHORTHAND) return List.of(group.group("reps"));
        if (group.group("series") != null) {
            return Collections.nCopies(Integer.parseInt(group.group("series")), group.group("reps"));
        }
        return List.of(group.group("list").split("\\s*/\\s*"));
    }

    private static BigDecimal decimal(String value) {
        return new BigDecimal(value.replace(',', '.'));
    }

    private record ParseResult(ExerciseInput exercise, String issue) {
        static ParseResult exercise(ExerciseInput exercise) { return new ParseResult(exercise, null); }
        static ParseResult issue(String issue) { return new ParseResult(null, issue); }
    }
}
