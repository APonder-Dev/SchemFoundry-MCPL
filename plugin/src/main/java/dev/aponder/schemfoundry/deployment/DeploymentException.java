package dev.aponder.schemfoundry.deployment;

/** Failure raised before any world modification: the deployment is cancelled, nothing needs restoring. */
public final class DeploymentException extends Exception {
    private static final long serialVersionUID = 1L;

    public DeploymentException(String message) {
        super(message);
    }
}
