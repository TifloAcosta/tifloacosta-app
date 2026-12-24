package com.tifloacosta.nativeprototype

import org.junit.Assert.*
import org.junit.Test

class NativeSupportReportLogicTest {
    private fun report(steps: String = "", diagnostic: String? = null) =
        NativeSupportReportLogic.format("Incidencia", "Sección", "TalkBack",
            "Descripción", "  El botón no se anuncia.  ", "Pasos", steps,
            "Diagnóstico", diagnostic)

    @Test fun noOptionalDataByDefault() {
        assertEquals("Incidencia\nSección: TalkBack\n\nDescripción:\nEl botón no se anuncia.", report())
        assertEquals(report(), report("   ", "   "))
    }

    @Test fun includesOnlyExplicitOptionalFields() {
        val steps = "Abrir Configuración."
        assertTrue(report(steps).endsWith("Pasos:\n$steps"))
        assertFalse(report(steps).contains("Diagnóstico"))
        assertTrue(report(diagnostic = "Android: 15").endsWith("Diagnóstico:\nAndroid: 15"))
        assertFalse(report(diagnostic = "Android: 15").contains("Pasos"))
        assertTrue(report(steps, "Android: 15").contains("Pasos:\n$steps\n\nDiagnóstico:\nAndroid: 15"))
    }
}
