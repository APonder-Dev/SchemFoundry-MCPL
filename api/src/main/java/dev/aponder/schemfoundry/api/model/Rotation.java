package dev.aponder.schemfoundry.api.model;

/**
 * Clockwise rotation around the Y axis as seen from above (north = -Z, east = +X).
 * Equivalent to WorldEdit's {@code //rotate <degrees>}, i.e. {@code AffineTransform.rotateY(-degrees)}.
 */
public enum Rotation {
    NONE(0), CLOCKWISE_90(90), CLOCKWISE_180(180), CLOCKWISE_270(270);

    private final int degrees;

    Rotation(int degrees) {
        this.degrees = degrees;
    }

    public int degrees() {
        return degrees;
    }

    public Rotation next() {
        return values()[(ordinal() + 1) % 4];
    }

    public static Rotation fromDegrees(int degrees) {
        int normalized = Math.floorMod(degrees, 360);
        for (Rotation r : values()) {
            if (r.degrees == normalized) {
                return r;
            }
        }
        throw new IllegalArgumentException("Rotation must be a multiple of 90 degrees: " + degrees);
    }

    /** Rotated X component of a relative offset. */
    public int rotateX(int dx, int dz) {
        return switch (this) {
            case NONE -> dx;
            case CLOCKWISE_90 -> -dz;
            case CLOCKWISE_180 -> -dx;
            case CLOCKWISE_270 -> dz;
        };
    }

    /** Rotated X component of a fractional offset (entities). */
    public double rotateXd(double dx, double dz) {
        return switch (this) {
            case NONE -> dx;
            case CLOCKWISE_90 -> -dz;
            case CLOCKWISE_180 -> -dx;
            case CLOCKWISE_270 -> dz;
        };
    }

    /** Rotated Z component of a fractional offset (entities). */
    public double rotateZd(double dx, double dz) {
        return switch (this) {
            case NONE -> dz;
            case CLOCKWISE_90 -> dx;
            case CLOCKWISE_180 -> -dz;
            case CLOCKWISE_270 -> -dx;
        };
    }

    /** Rotated Z component of a relative offset. */
    public int rotateZ(int dx, int dz) {
        return switch (this) {
            case NONE -> dz;
            case CLOCKWISE_90 -> dx;
            case CLOCKWISE_180 -> -dz;
            case CLOCKWISE_270 -> -dx;
        };
    }
}
