package dev.aponder.schemfoundry.deployment;

import java.util.UUID;

/**
 * Who a deployment runs for. {@code skipProtection} is only ever set by the built-in self-test (console,
 * no player), and every such use is written to the audit log.
 */
public record DeploymentActor(UUID id, String name, boolean skipProtection) {
}
