package com.jondreich.createpneumatics.pneumatic;

/**
 * Pure math for the live pneumatic supply and package-congestion model. No Minecraft or Create types are
 * referenced here, so the balance can be reasoned about (and tested) in isolation.
 *
 * <p>The model keeps no stored air. A run's supply is the sum of the absolute RPM of the compressors
 * coupled to terminals on that run, and every tube block in the run shares it. Packages currently in the
 * run's tubes slow the whole line by the square root of their count:
 * <pre>
 *   supply(run)      = Σ min(|RPM|, MAX_COMPRESSOR_RPM)
 *   airPerBlock      = supply / tubeLength
 *   momentSpeed      = 2 × sqrt(airPerBlock) / sqrt(packagesInTube)   blocks/s
 *                    = 0                                              when airPerBlock < MIN_AIR_PER_BLOCK
 *   momentSpeed      = min(momentSpeed, MAX_CARRIER_SPEED)
 * </pre>
 *
 * <p>Packages are held to the segment-clearance rule, so at a steady dispatch rate {@code sendRate}
 * Little's law gives {@code packagesInTube = sendRate × tubeLength / momentSpeed}. Substituting that into
 * the moment formula and solving for speed yields the busy-line equilibrium:
 * <pre>
 *   busySpeed = 4 × supply / (tubeLength² × sendRate)
 * </pre>
 * Code never computes busy speed directly; live updates settle there on their own. In that equilibrium,
 * 4× packages in one moment halves speed, 2× send rate halves busy speed, and 2× length quarters it.
 */
public final class PneumaticMath {
    private PneumaticMath() {}

    /**
     * One compressor's contribution to its run's supply: its absolute RPM, capped at
     * {@link PneumaticConstants#MAX_COMPRESSOR_RPM}. Non-finite or zero speeds contribute 0.
     */
    public static double compressorSupplyRpm(double rpm) {
        if (!Double.isFinite(rpm)) return 0;
        return Math.min(Math.abs(rpm), PneumaticConstants.MAX_COMPRESSOR_RPM);
    }

    /** Supply RPM per tube block; 0 for an empty run. */
    public static double airPerBlock(double supplyRpm, int tubeLength) {
        if (tubeLength <= 0 || !Double.isFinite(supplyRpm) || supplyRpm <= 0) return 0;
        return supplyRpm / tubeLength;
    }

    /** True when the run has at least the minimum supply per block needed to launch packages. */
    public static boolean hasEnoughPressure(double supplyRpm, int tubeLength) {
        return airPerBlock(supplyRpm, tubeLength) >= PneumaticConstants.MIN_AIR_PER_BLOCK;
    }

    /**
     * Package speed in blocks per second for the given supply and tube length with one package in the
     * tubes. Equivalent to {@link #carrierSpeed(double, int, int)} with {@code packagesInTube = 1}.
     */
    public static double carrierSpeed(double supplyRpm, int tubeLength) {
        return carrierSpeed(supplyRpm, tubeLength, 1);
    }

    /**
     * Instantaneous package speed in blocks per second for the given supply, tube length and number of
     * packages currently in the run's tubes:
     * {@code min(MAX_CARRIER_SPEED, 2 × sqrt(supply / tubeLength) / sqrt(packagesInTube))}. Returns 0
     * below {@link PneumaticConstants#MIN_AIR_PER_BLOCK} air per block. A count of 0 or less is treated
     * as 1 (the package being evaluated).
     */
    public static double carrierSpeed(double supplyRpm, int tubeLength, int packagesInTube) {
        return carrierSpeedForDensity(airPerBlock(supplyRpm, tubeLength), packagesInTube);
    }

    /**
     * Package speed in blocks per second for an air-per-block density with one package in the tubes.
     */
    public static double carrierSpeedForDensity(double airPerBlock) {
        return carrierSpeedForDensity(airPerBlock, 1);
    }

    /**
     * Instantaneous package speed in blocks per second for an air-per-block density and a package count:
     * {@code min(MAX_CARRIER_SPEED, 2 × sqrt(airPerBlock) / sqrt(packagesInTube))}. Non-finite, negative
     * densities or densities below {@link PneumaticConstants#MIN_AIR_PER_BLOCK} give 0; a count of 0 or
     * less is treated as 1. The maximum speed cap applies after the congestion divisor, so extra supply can
     * offset congestion up to {@link PneumaticConstants#MAX_CARRIER_SPEED}.
     */
    public static double carrierSpeedForDensity(double airPerBlock, int packagesInTube) {
        if (!Double.isFinite(airPerBlock) || airPerBlock < PneumaticConstants.MIN_AIR_PER_BLOCK) return 0;
        int packages = Math.max(1, packagesInTube);
        double speed = PneumaticConstants.CARRIER_SPEED_FACTOR * Math.sqrt(airPerBlock) / Math.sqrt(packages);
        return Math.min(speed, PneumaticConstants.MAX_CARRIER_SPEED);
    }

    /** Ticks needed for a package to travel one tube block at the given speed. */
    public static double ticksPerBlock(double speedBlocksPerSecond) {
        if (!Double.isFinite(speedBlocksPerSecond) || speedBlocksPerSecond <= 0)
            return Double.POSITIVE_INFINITY;
        return 20.0 / speedBlocksPerSecond;
    }
}
