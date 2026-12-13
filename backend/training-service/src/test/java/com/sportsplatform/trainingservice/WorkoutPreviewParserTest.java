package com.sportsplatform.trainingservice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class WorkoutPreviewParserTest {
    private final WorkoutPreviewParser parser = new WorkoutPreviewParser();

    @Test
    void parsesExplicitAndCompactLinesWithoutInventingValues() {
        WorkoutPreview preview = parser.parse("Press de banca: 3x8 @ 42,5 kg total rpe 8\n" +
                "Press banca 2×10 40 lb por mancuerna");

        assertEquals(2, preview.exercises().size());
        assertEquals(5, preview.exercises().stream().mapToInt(exercise -> exercise.sets().size()).sum());
        assertEquals(new BigDecimal("42.5"), preview.exercises().getFirst().sets().getFirst().weight());
        assertEquals(WeightMode.PER_DUMBBELL, preview.exercises().get(1).sets().getFirst().weightMode());
        assertNull(preview.exercises().get(1).sets().getFirst().rpe());
        assertEquals(0, preview.issues().size());
    }

    @Test
    void reportsAmbiguousAndTrailingTextWithoutReturningThatExercise() {
        WorkoutPreview preview = parser.parse("Squat: 3x8 40 kg total\n" +
                "Press: 3x8 @ 40 kg total maybe 50\n" +
                "Deadlift: 2x5 @ 120 kg");

        assertEquals(0, preview.exercises().size());
        assertEquals(3, preview.issues().size());
        assertEquals(1, preview.issues().getFirst().line());
        assertEquals("La línea contiene un dato inválido o texto adicional; revisa el formato completo.",
                preview.issues().getFirst().message());
    }

    @Test
    void rejectsCompactLinesWithMissingSeparatorAndEmptyInput() {
        WorkoutPreview compact = parser.parse("Press 3x840 kg total");
        assertEquals(0, compact.exercises().size());
        assertEquals(1, compact.issues().size());

        WorkoutPreview multiple = parser.parse("Press 3X8 2x10 40 kg total");
        assertEquals(0, multiple.exercises().size());
        assertEquals(1, multiple.issues().size());

        WorkoutPreview oversized = parser.parse("Press 1000x8 2x10 40 kg total");
        assertEquals(0, oversized.exercises().size());
        assertEquals(1, oversized.issues().size());

        WorkoutPreview empty = parser.parse("  \n");
        assertEquals(0, empty.exercises().size());
        assertEquals(1, empty.issues().size());
        assertEquals(1, empty.issues().getFirst().line());
    }

    @Test
    void rejectsMissingUnitOrModeInvalidRpeAndOverLimitSeries() {
        WorkoutPreview preview = parser.parse("Row: 3x8 @ 40 total\n" +
                "Row: 3x8 @ 40 kg\n" +
                "Row: 3x8 @ 40 kg total rpe 10.1\n" +
                "Row: 101x8 @ 40 kg total\n" +
                "Row: 3x0 @ 40 kg total");

        assertEquals(0, preview.exercises().size());
        assertEquals(5, preview.issues().size());
        assertEquals("Falta indicar kg o lb; la unidad no se presupone.", preview.issues().get(0).message());
        assertEquals("Falta indicar si el peso es total o por mancuerna.", preview.issues().get(1).message());
    }

    @Test
    void enforcesLineNameAndTextLimitsWhileKeepingValidLinesInOrder() {
        String valid = "Curl: 1x12 @ 10 kg total";
        String tooLongName = "N".repeat(201) + ": 1x8 @ 1 kg total";
        String tooLongLine = "N".repeat(301) + " 1x8 @ 1 kg total";
        String text = valid + "\n" + tooLongName + "\n" + tooLongLine + "\n" +
                IntStream.range(0, 98).mapToObj(index -> "Curl " + index + ": 1x12 @ 10 kg total")
                        .collect(Collectors.joining("\n"));

        WorkoutPreview preview = parser.parse(text);

        assertEquals(98, preview.exercises().size());
        assertEquals(3, preview.issues().size());
        assertEquals(101, preview.issues().getLast().line());
        assertEquals("Curl", preview.exercises().getFirst().exerciseName());
        WorkoutPreview tooManyLines = parser.parse(IntStream.range(0, 101)
                .mapToObj(index -> valid).collect(Collectors.joining("\n")));
        assertEquals(100, tooManyLines.exercises().size());
        assertEquals(1, tooManyLines.issues().size());
        assertEquals(101, tooManyLines.issues().getFirst().line());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Press banca 10/8/6 con 80 kg total.",
            "Press banca 10 / 8 / 6 CON 80KG TOTAL",
            "Press banca 10 con 80 kg total y 8/6 con 80 kg total",
            "Press banca 10x80 kg y 8x80 kg Y 6x80 kg total"
    })
    void expandsOrderedRepetitions(String text) {
        WorkoutPreview preview = parser.parse(text);
        assertEquals(List.of(), preview.issues());
        assertEquals(List.of(new ExerciseInput(null, "Press banca", List.of(
                new SetInput(10, new BigDecimal("80"), WeightUnit.kg, WeightMode.TOTAL, null),
                new SetInput(8, new BigDecimal("80"), WeightUnit.kg, WeightMode.TOTAL, null),
                new SetInput(6, new BigDecimal("80"), WeightUnit.kg, WeightMode.TOTAL, null)
        ))), preview.exercises());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Curl alterno 8x20 kg y 10/9/8 con 17,5 kg por mancuerna",
            "Curl alterno 8 con 20 kg por mancuerna y 10/9/8 con 17.5 kg per dumbbell."
    })
    void appliesOneFinalModeOrIndividualModesWithoutChangingTheWeights(String text) {
        WorkoutPreview preview = parser.parse(text);
        assertEquals(List.of(), preview.issues());
        assertEquals(List.of(new ExerciseInput(null, "Curl alterno", List.of(
                new SetInput(8, new BigDecimal("20"), WeightUnit.kg, WeightMode.PER_DUMBBELL, null),
                new SetInput(10, new BigDecimal("17.5"), WeightUnit.kg, WeightMode.PER_DUMBBELL, null),
                new SetInput(9, new BigDecimal("17.5"), WeightUnit.kg, WeightMode.PER_DUMBBELL, null),
                new SetInput(8, new BigDecimal("17.5"), WeightUnit.kg, WeightMode.PER_DUMBBELL, null)
        ))), preview.exercises());
    }

    @Test
    void preservesPhysicalLinesAndAppliesUnitAndEffortOnlyToTheirOwnGroup() {
        WorkoutPreview preview = parser.parse("Remo 1x5 20 kg total; error\r\n\n"
                + "Mal; Press y giro 1×6 con 17,125 kg por mancuerna y 8 con 60 lb total RPE 9,5.");
        assertEquals(List.of(1, 3), preview.issues().stream().map(PreviewIssue::line).toList());
        assertEquals(List.of("Remo", "Press y giro"),
                preview.exercises().stream().map(ExerciseInput::exerciseName).toList());
        assertEquals(List.of(
                new SetInput(6, new BigDecimal("17.125"), WeightUnit.kg, WeightMode.PER_DUMBBELL, null),
                new SetInput(8, new BigDecimal("60"), WeightUnit.lb, WeightMode.TOTAL, new BigDecimal("9.5"))
        ), preview.exercises().getLast().sets());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Press banca 10/8/6 con 80 kg",
            "Curl alterno 8x20 kg y 10/9/8 con 17,5 kg",
            "Remo 2x10 20 kg",
            "Remo 10 con 40 kg total y 8 con 50 lb",
            "Remo 10 con 40 kg total y 8 con 50 lb y 6 con 60 lb total",
            "Remo 1x8 con 20 kg RPE 8"
    })
    void requiresAnUnambiguousMode(String text) {
        assertEquals("Falta indicar si el peso es total o por mancuerna.", onlyIssue(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Prensa 3x10 con 60 kg por lado",
            "Prensa 8x60 kg POR LADO y 10/8 con 50 kg total"
    })
    void requestsRealTotalInsteadOfInferringIt(String text) {
        assertEquals("El peso por lado es ambiguo. Indica el peso total real con su unidad.", onlyIssue(text));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Press 10/8/6 con 80 total", "Press 8x20 y 10/9 con 15 kg total",
            "Press 10//8 con 80 kg total", "Press 10/8 con kg total", "Press 10/8 80 kg total",
            "Press 10/8 y 10 con 80 kg total", "Press 10/8 con 80 kg total extra",
            "Press 10/8 con 80 kg total y", "Press 3x840 kg y 10/8 con 80 kg total",
            "Press 3x80 kg total", "Press 10/8 con 80 kg y Remo 8 con 20 kg total",
            "Press 10/8 con 80 kg total, Remo 8 con 20 kg total", "Press 10/8 3x8 60 kg total",
            "Press banca 10 8 6 con 80 kg total", "Remo 10 8/6 con 20 kg total",
            "Press - 8 con 20 kg total", "8 2x10 40 kg total", "Press x 8 con 20 kg total",
            "Press -3x8 2x10 40 kg total", "Press 10/8: 2x10 @ 40 kg total",
            "Press 8 con 20 kg total por mancuerna", "Press 8 con 20 kg total 8",
            "Corrige Press 3x8 con 80 kg total", "Cambia Press 10/8 con 80 kg total", " ; ; "
    })
    void rejectsAmbiguousOrIncompleteExpressionsAsAWhole(String text) {
        onlyIssue(text);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "0x8 con 40 kg total", "99x8 con 40 kg y 10/8 con 30 kg total",
            "10/0 con 80 kg total", "2147483648 con 80 kg total", "10/-8 con 80 kg total",
            "8 con -1 kg total", "8 con 10000000 kg total", "8 con 1.2345 kg total",
            "8 con 20 kg total rpe 0.9", "8 con 20 kg total rpe 10.1", "8 con 20 kg total rpe 8.00"
    })
    void rejectsOutOfRangeValues(String body) {
        onlyIssue("Remo " + body);
    }

    @Test
    void acceptsExactLimitsAndCapsExercisesAcrossSemicolons() {
        String expression = "N".repeat(200) + " 99x2147483647 con 9999999,999 kg rpe 1 y 1 con 0 lb total rpe 10";
        WorkoutPreview preview = parser.parse(expression + " ".repeat(300 - expression.length()));
        assertEquals(List.of(), preview.issues());
        List<SetInput> sets = preview.exercises().getFirst().sets();
        assertEquals(100, sets.size());
        assertEquals(new SetInput(Integer.MAX_VALUE, new BigDecimal("9999999.999"), WeightUnit.kg,
                WeightMode.TOTAL, BigDecimal.ONE), sets.getFirst());
        assertEquals(new SetInput(1, BigDecimal.ZERO, WeightUnit.lb, WeightMode.TOTAL, BigDecimal.TEN),
                sets.getLast());
        onlyIssue(expression + " ".repeat(301 - expression.length()));

        String valid = "Remo 1x8 10 kg total";
        WorkoutPreview overflow = parser.parse((valid + ";" + valid + "\n").repeat(50) + valid);
        assertEquals(100, overflow.exercises().size());
        assertEquals(List.of(new PreviewIssue(51, "La vista previa admite como máximo 100 ejercicios.")),
                overflow.issues());
    }

    @Test
    void doesNotInterpretAnEmbeddedCorrectionAsAnExercise() {
        WorkoutPreview preview = parser.parse("Remo 1x8 20 kg total; Corrige Press 3x8 con 80 kg total");
        assertEquals(List.of("Remo"), preview.exercises().stream().map(ExerciseInput::exerciseName).toList());
        assertEquals(1, preview.issues().size());
        assertEquals(1, preview.issues().getFirst().line());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Prensa 45 grados 3x10 60 kg total", "Remo 2 3x10 60 kg total",
            "Elevaciones en Y: 3x10 @ 60 kg total", "Press X: 3x10 @ 60 kg total"})
    void preservesCatalogNamesBeforeAnUnambiguousSetMarker(String text) {
        WorkoutPreview preview = parser.parse(text);
        assertEquals(List.of(), preview.issues());
        assertEquals(text.substring(0, text.indexOf(" 3x10")).replace(":", ""),
                preview.exercises().getFirst().exerciseName());
    }

    private String onlyIssue(String text) {
        WorkoutPreview preview = parser.parse(text);
        assertEquals(List.of(), preview.exercises());
        assertEquals(1, preview.issues().size());
        return preview.issues().getFirst().message();
    }
}
