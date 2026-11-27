package dev.aponder.schemfoundry.deployment;

import java.util.logging.Logger;

/**
 * Test-only failure injection, enabled exclusively by JVM system properties (never by config files):
 * <ul>
 *   <li>{@code -Dschemfoundry.test.fail-blueprint=<id>}: deployments of that blueprint throw after excavation,
 *       exercising automatic rollback and refunds</li>
 *   <li>{@code -Dschemfoundry.test.halt-blueprint=<id>}: the JVM is halted mid-paste, exercising crash recovery</li>
 * </ul>
 */
final class FaultInjection {
    private static final String FAIL = System.getProperty("schemfoundry.test.fail-blueprint");
    private static final String HALT = System.getProperty("schemfoundry.test.halt-blueprint");

    private FaultInjection() {
    }

    static void announce(Logger log) {
        if (FAIL != null) {
            log.warning("TEST FAULT INJECTION ACTIVE: deployments of '" + FAIL + "' will fail after excavation.");
        }
        if (HALT != null) {
            log.warning("TEST FAULT INJECTION ACTIVE: deploying '" + HALT + "' halts the server mid-build.");
        }
    }

    /** Called after excavation, while pasting. */
    static void duringPaste(DeploymentRecord r, Logger log) {
        if (FAIL != null && FAIL.equals(r.blueprintId)) {
            throw new IllegalStateException("Injected test failure during PASTING");
        }
        if (HALT != null && HALT.equals(r.blueprintId)) {
            log.severe("Injected test crash: halting the JVM during PASTING of deployment " + r.id);
            Runtime.getRuntime().halt(137);
        }
    }
}
