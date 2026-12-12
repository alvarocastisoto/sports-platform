package com.sportsplatform.trainingservice;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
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
}
