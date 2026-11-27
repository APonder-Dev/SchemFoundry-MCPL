package dev.aponder.schemfoundry.api.protection;

import dev.aponder.schemfoundry.api.model.BlockPosition;

/**
 * A provider's decision. {@link Decision#UNKNOWN} is treated as a denial when
 * {@code protection.deny-unknown-results} is enabled (the default).
 */
public record ProtectionResult(Decision decision, String provider, String reason, BlockPosition sample) {
    public enum Decision { ALLOW, DENY, UNKNOWN }

    public static ProtectionResult allow(String provider) {
        return new ProtectionResult(Decision.ALLOW, provider, "", null);
    }

    public static ProtectionResult deny(String provider, String reason, BlockPosition sample) {
        return new ProtectionResult(Decision.DENY, provider, reason, sample);
    }

    public static ProtectionResult unknown(String provider, String reason) {
        return new ProtectionResult(Decision.UNKNOWN, provider, reason, null);
    }
}
