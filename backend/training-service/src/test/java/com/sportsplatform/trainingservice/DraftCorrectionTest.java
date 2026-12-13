package com.sportsplatform.trainingservice;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class DraftCorrectionTest {
    private final WorkoutPreviewParser parser = new WorkoutPreviewParser();

    @Test
    void targetsOneFieldWithoutSupplyingOtherValues() {
        assertEquals(new DraftCorrection(1, null, "Press francés", null, null, null, null),
                parser.parse("Cambia el ejercicio 1 por Press francés.").correction());
        assertEquals(new DraftCorrection(2, 1, null, null, null, new BigDecimal("17.5"), WeightUnit.lb),
                parser.parse("Corrige ejercicio 2, serie 1 a 17,5 LB").correction());
        assertEquals(new DraftCorrection(100, 100, null, null, 8, null, null),
                parser.parse("Cambia ejercicio 100 serie 100 a 8 repeticiones").correction());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Corrige a 20 kg", "Cambia ejercicio 1 a 20 kg", "Cambia ejercicio 1 a kg",
            "Cambia ejercicio 0 por Remo", "Cambia ejercicio 101 por Remo",
            "Corrige ejercicio 1 serie 101 a 9 reps", "Corrige ejercicio 1 serie 1 a 0 reps",
            "Corrige ejercicio 1 serie 1 a 2147483648 reps", "Corrige ejercicio 1 serie 1 a 12",
            "Corrige ejercicio 1 serie 1 a 12.1234 kg", "Cambia ejercicio 1 serie 1 a 12 kg por lado",
            "Cambia ejercicio 1 por Remo y cambia el peso", "Cambia ejercicio 1 por Curl y corrige la carga",
            "Corrige ejercicio 1 por Remo; Press 3x8 con 10 kg total",
            "Cambia ejercicio 1 por Remo\nCambia ejercicio 2 por Curl"
    })
    void refusesAmbiguousOrInvalidChanges(String text) {
        WorkoutPreview preview = parser.parse(text);
        assertNull(preview.correction());
        assertTrue(preview.exercises().isEmpty());
        assertFalse(preview.issues().isEmpty());
    }
}
