package com.jondreich.createpneumatics.pneumatic;

/**
 * Pure math for the live pneumatic supply model. No Minecraft or Create types are referenced here,
 * so the balance can be reasoned about (and tested) in isolation.
 *
 * <p>The model keeps no stored air. A run's supply is the sum of the absolute RPM of the compressors
 * coupled to terminals on that run, and every tube block in the run shares it:
 * <pre>
 *   supply(run)     = Σ min(|RPM|, MAX_COMPRESSOR_RPM)
 *   airPerBlock     = supply / tubeLength
 *   speed           = 2 × sqrt(airPerBlock)   blocks/s, capped at MAX_CARRIER_SPEED
 *                   = 0                        when airPerBlock < MIN_AIR_PER_BLOCK
 * </pre>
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
     * Package speed in blocks per second for the given supply and tube length. Returns 0 below
     * {@link PneumaticConstants#MIN_AIR_PER_BLOCK} air per block, then rises as
     * {@code 2 × sqrt(airPerBlock)}, capped at {@link PneumaticConstants#MAX_CARRIER_SPEED}.
     */
    public static double carrierSpeed(double supplyRpm, int tubeLength) {
        return carrierSpeedForDensity(airPerBlock(supplyRpm, tubeLength));
    }

    /**
     * Package speed in blocks per second for an air-per-block density. Non-finite or negative
     * densities are treated as 0. See {@link #carrierSpeed(double, int)} for the curve.
     */
    public static double carrierSpeedForDensity(double airPerBlock) {
        if (!Double.isFinite(airPerBlock) || airPerBlock < PneumaticConstants.MIN_AIR_PER_BLOCK) return 0;
        double speed = PneumaticConstants.CARRIER_SPEED_FACTOR * Math.sqrt(airPerBlock);
        return Math.min(speed, PneumaticConstants.MAX_CARRIER_SPEED);
    }

    /** Ticks needed for a package to travel one tube block at the given speed. */
    public static double ticksPerBlock(double speedBlocksPerSecond) {
        if (!Double.isFinite(speedBlocksPerSecond) || speedBlocksPerSecond <= 0)
            return Double.POSITIVE_INFINITY;
        return 20.0 / speedBlocksPerSecond;
    }
}
