package com.pulsyn.diagnosis;

public record DiagnosisResult(
        String classification,
        String observedFact,
        String diagnosticInterpretation,
        String possibleCause,
        String confidenceLevel, // LOW | MEDIUM | HIGH
        String uncertaintyNote,
        String severity         // LOW | MEDIUM | HIGH | CRITICAL
) {}
