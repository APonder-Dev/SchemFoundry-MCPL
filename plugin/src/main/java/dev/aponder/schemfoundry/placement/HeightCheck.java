package dev.aponder.schemfoundry.placement;

import dev.aponder.schemfoundry.api.model.BlockBounds;
import dev.aponder.schemfoundry.api.model.ValidationIssue;
import java.util.Optional;

/** World build-limit validation. The world's maximum height is exclusive. */
public final class HeightCheck {
    private HeightCheck() {
    }

    public static Optional<ValidationIssue> check(BlockBounds bounds, int worldMinY, int worldMaxYExclusive) {
        if (bounds.minY() >= worldMinY && bounds.maxY() < worldMaxYExclusive) {
            return Optional.empty();
        }
        int height = bounds.sizeY();
        int lowestBase = worldMinY;
        int highestTop = worldMaxYExclusive - 1;
        return Optional.of(new ValidationIssue("HEIGHT_LIMIT",
                "Part of this schematic exceeds the world's build limits: it needs Y " + bounds.minY() + " to "
                        + bounds.maxY() + ", but the world allows Y " + lowestBase + " to " + highestTop
                        + " (structure height " + height + ")."));
    }
}
