package com.tifloacosta.nativeprototype

/** A local, deterministic text formatter. A null diagnostic is never added. */
internal object NativeSupportReportLogic {
    fun format(subject: String, section: String, category: String, description: String,
               detail: String, stepsLabel: String, steps: String, diagnosticLabel: String,
               diagnostic: String?): String = buildString {
        append(subject).append('\n').append(section).append(": ").append(category)
        append("\n\n").append(description).append(":\n").append(detail.trim())
        if (steps.isNotBlank()) append("\n\n").append(stepsLabel).append(":\n").append(steps.trim())
        if (!diagnostic.isNullOrBlank()) append("\n\n").append(diagnosticLabel).append(":\n").append(diagnostic)
    }
}
