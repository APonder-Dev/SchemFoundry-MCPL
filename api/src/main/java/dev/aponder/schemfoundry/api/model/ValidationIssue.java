package dev.aponder.schemfoundry.api.model;

import java.util.List;

/**
 * One reason a placement failed validation.
 *
 * @param code    stable machine-readable code (for example {@code HEIGHT_LIMIT})
 * @param message human-readable explanation
 * @param samples a bounded sample of offending positions (may be empty)
 */
public record ValidationIssue(String code, String message, List<BlockPosition> samples) {
    public ValidationIssue {
        samples = List.copyOf(samples);
    }

    public ValidationIssue(String code, String message) {
        this(code, message, List.of());
    }
}
