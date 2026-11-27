package dev.aponder.schemfoundry.api.model;

import java.util.List;

/**
 * Immutable result of validating one exact placement plan.
 *
 * @param excavations    existing non-air blocks that will be removed (set to air)
 * @param placements     schematic blocks that will be written
 * @param replacements   placements that overwrite an existing non-air block
 * @param affectedBlocks every position the deployment will modify
 */
public record ValidationReport(ValidationStatus status, List<ValidationIssue> issues, long excavations,
                               long placements, long replacements, long affectedBlocks, int affectedChunks,
                               long durationMillis) {
    public ValidationReport {
        issues = List.copyOf(issues);
    }

    public boolean valid() {
        return status == ValidationStatus.VALID;
    }

    public static ValidationReport pending() {
        return new ValidationReport(ValidationStatus.PENDING, List.of(), 0, 0, 0, 0, 0, 0);
    }
}
