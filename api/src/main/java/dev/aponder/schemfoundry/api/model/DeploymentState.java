package dev.aponder.schemfoundry.api.model;

/** Authoritative deployment lifecycle states. */
public enum DeploymentState {
    CREATED, RESERVING, SNAPSHOTTING, EXCAVATING, PASTING, VERIFYING, COMMITTING, COMPLETED,
    FAILED, ROLLING_BACK, RECOVERY_REQUIRED, ROLLED_BACK, CANCELLED;

    /** True when no further automatic transition will happen. */
    public boolean isTerminal() {
        return this == COMPLETED || this == ROLLED_BACK || this == CANCELLED || this == RECOVERY_REQUIRED;
    }

    /** True when the world may contain modifications made by this deployment. */
    public boolean mayHaveModifiedWorld() {
        return this == EXCAVATING || this == PASTING || this == VERIFYING || this == COMMITTING
                || this == COMPLETED || this == FAILED || this == ROLLING_BACK || this == RECOVERY_REQUIRED;
    }
}
