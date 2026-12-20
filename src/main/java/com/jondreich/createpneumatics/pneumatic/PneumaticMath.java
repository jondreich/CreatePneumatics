package com.jondreich.createpneumatics.pneumatic;

/**
 * Pure math for the pneumatic pressure model. No Minecraft or Create types are referenced here,
 * so the balance can be reasoned about (and tested) in isolation.
 *
 * <p>The model deliberately keeps one scalar AIR value per connected pipe run instead of a value per
 * pipe cell. Capacity and fill rate scale with the run's length:
 * <pre>
 *   capacity(run)   = MAX_AIR_PER_PIPE × pipes
 *   fill rate(run)  = AIR_PER_PIPE_PER_SECOND_AT_FULL_RPM × pipes × speedFraction
 *   AIR per pipe    = air / pipes
 *   target          = MIN_AIR_PER_PIPE + (MAX_AIR_PER_PIPE − MIN_AIR_PER_PIPE) × power   (per pipe)
 * </pre>
 * Compressors fill up to the target their RPM sets; air above it bleeds away.
 */
public final class PneumaticMath {
    private PneumaticMath() {}

    /** Maximum AIR the run can store. */
    public static double capacity(int pipeCount) {
        if (pipeCount <= 0) return 0;
        return (double) PneumaticConstants.MAX_AIR_PER_PIPE * pipeCount;
    }

    /**
     * Compressor power fraction, clamped to [0, 1]; 0 when stopped, 1 at full RPM or above.
     * Rotation direction does not matter (compressors run either way), so negative RPM is
     * treated as full power by its magnitude.
     */
    public static double compressorPowerFraction(double rpm) {
        double abs = Math.abs(rpm);
        if (abs <= 0) return 0;
        return Math.min(1, abs / PneumaticConstants.COMPRESSOR_FULL_RPM);
    }

    /**
     * AIR generated per second by a run containing compressors whose power fractions are summed.
     * A single compressor at full speed in a 10-pipe run generates 4 × 10 = 40 AIR/s.
     */
    public static double fillPerSecond(int pipeCount, double summedCompressorPower) {
        if (pipeCount <= 0 || summedCompressorPower <= 0) return 0;
        return (double) PneumaticConstants.AIR_PER_PIPE_PER_SECOND_AT_FULL_RPM * pipeCount * summedCompressorPower;
    }

    /** Air per pipe (pressure density); 0 for an empty run. */
    public static double airPerPipe(double air, int pipeCount) {
        if (pipeCount <= 0) return 0;
        return Math.max(0, air) / pipeCount;
    }

    /** True when the run has at least the minimum pressure density needed to launch carriers. */
    public static boolean hasEnoughPressure(double air, int pipeCount) {
        return pipeCount > 0 && airPerPipe(air, pipeCount) >= PneumaticConstants.MIN_AIR_PER_PIPE;
    }

    /**
     * Carrier speed in blocks per second for the current amount of AIR in a run.
     * Returns 0 when pressure is below the minimum threshold (not enough pressure),
     * rises linearly from {@link PneumaticConstants#MIN_CARRIER_SPEED} at
     * {@link PneumaticConstants#MIN_AIR_PER_PIPE} to {@link PneumaticConstants#MAX_CARRIER_SPEED} at
     * {@link PneumaticConstants#MAX_AIR_PER_PIPE}, and clamps at the maximum.
     */
    public static double carrierSpeed(double air, int pipeCount) {
        if (pipeCount <= 0) return 0;
        return carrierSpeedForDensity(airPerPipe(air, pipeCount));
    }

    /**
     * Carrier speed in blocks per second for a pressure density (AIR per pipe). Non-finite
     * densities are treated as 0. See {@link #carrierSpeed(double, int)} for the curve.
     */
    public static double carrierSpeedForDensity(double airPerPipe) {
        if (!Double.isFinite(airPerPipe)) return 0;
        if (airPerPipe < PneumaticConstants.MIN_AIR_PER_PIPE) return 0;
        double spanAir = PneumaticConstants.MAX_AIR_PER_PIPE - PneumaticConstants.MIN_AIR_PER_PIPE;
        double spanSpeed = PneumaticConstants.MAX_CARRIER_SPEED - PneumaticConstants.MIN_CARRIER_SPEED;
        if (spanAir <= 0) return PneumaticConstants.MAX_CARRIER_SPEED;
        double t = (airPerPipe - PneumaticConstants.MIN_AIR_PER_PIPE) / spanAir;
        t = Math.max(0, Math.min(1, t));
        return PneumaticConstants.MIN_CARRIER_SPEED + spanSpeed * t;
    }

    /** Ticks needed for a carrier to travel one pipe block at the given speed. */
    public static double ticksPerBlock(double speedBlocksPerSecond) {
        if (speedBlocksPerSecond <= 0) return Double.POSITIVE_INFINITY;
        return 20.0 / speedBlocksPerSecond;
    }

    /** AIR charged when a carrier is launched for a route of the given number of pipe blocks. */
    public static int tripCost(int routeBlocks) {
        if (routeBlocks <= 0) return PneumaticConstants.AIR_COST_PER_CARRIER;
        return PneumaticConstants.AIR_COST_PER_CARRIER
                + PneumaticConstants.AIR_COST_PER_BLOCK_TRAVELED * routeBlocks;
    }

    /** True when the run has both enough total AIR and enough pressure density to pay for a trip. */
    public static boolean canAffordTrip(double air, int pipeCount, int routeBlocks) {
        if (!hasEnoughPressure(air, pipeCount)) return false;
        return air >= tripCost(routeBlocks);
    }

    /** Remaining AIR after a trip, never below 0. */
    public static double afterTrip(double air, int routeBlocks) {
        return Math.max(0, air - tripCost(routeBlocks));
    }

    /**
     * Pressure density (AIR per pipe) compressors with the given summed power hold their run at: 0 when
     * stopped, then from {@link PneumaticConstants#MIN_AIR_PER_PIPE} at the slowest turn rising linearly to
     * {@link PneumaticConstants#MAX_AIR_PER_PIPE} at full power.
     */
    public static double targetAirPerPipe(double power) {
        if (!(power > 0)) return 0;
        double span = PneumaticConstants.MAX_AIR_PER_PIPE - PneumaticConstants.MIN_AIR_PER_PIPE;
        return PneumaticConstants.MIN_AIR_PER_PIPE + span * Math.min(1, power);
    }

    /** AIR a run holds when its compressors' summed power is {@code power}. */
    public static double targetAir(int pipeCount, double power) {
        if (pipeCount <= 0) return 0;
        return targetAirPerPipe(power) * pipeCount;
    }

    /** AIR after bleeding for {@code ticks} towards {@code targetAir}; air at or below the target is kept. */
    public static double bleedTick(double air, int pipeCount, double targetAir, int ticks) {
        if (air <= targetAir) return air;
        double bled = (double) PneumaticConstants.BLEED_AIR_PER_PIPE_PER_SECOND * Math.max(1, pipeCount) * (ticks / 20.0);
        return Math.max(Math.max(0, targetAir), air - bled);
    }

    /** AIR after one tick of filling at the run's rate, clamped to capacity. */
    public static double fillTick(double air, int pipeCount, double summedCompressorPower, int ticks) {
        double cap = capacity(pipeCount);
        double added = fillPerSecond(pipeCount, summedCompressorPower) * (ticks / 20.0);
        return Math.max(0, Math.min(cap, air + added));
    }
}
