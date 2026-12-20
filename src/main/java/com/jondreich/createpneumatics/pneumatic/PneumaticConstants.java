package com.jondreich.createpneumatics.pneumatic;

/**
 * Every tunable number for the pneumatic system lives here.
 *
 * <p>All values are whole numbers in builder-friendly units:
 * <ul>
 *   <li><b>RPM</b> – Create rotation speed; a compressor's supply contribution is its RPM, capped at
 *       {@link #MAX_COMPRESSOR_RPM}.</li>
 *   <li><b>tube block</b> – one straight pressurized brass tube cell (glass pipe or inline gauge).</li>
 *   <li><b>air per block</b> – total compressor RPM divided by the run's tube length.</li>
 *   <li><b>speed</b> – blocks travelled per second (20 game ticks = 1 second).</li>
 * </ul>
 *
 * <h2>How the model feels in practice</h2>
 * <ul>
 *   <li>Pressure is live: <b>air per block = total compressor RPM / tube length</b>. Nothing is stored
 *       and no air is spent per trip; compressor stress is the ongoing cost.</li>
 *   <li>Below <b>1 RPM of supply per tube block</b> nothing moves. At exactly 1, packages travel at
 *       <b>2 blocks/s</b>.</li>
 *   <li><b>Speed = 2 × sqrt(air per block) / sqrt(packages in tube)</b> blocks/s, capped at
 *       <b>16 blocks/s</b> after the congestion divisor. Four times the air doubles speed; four times
 *       the tube length halves it; four times the packages in the tube halves it.</li>
 *   <li>A 16-block tube needs 16 RPM for 2 blocks/s (minimum), 256 RPM for 8 blocks/s, and
 *       4 × 256 = 1024 RPM for the 16 blocks/s maximum (with one package in the tube).</li>
 *   <li>Air per block of 1 / 4 / 16 / 64 gives 2 / 4 / 8 / 16 blocks/s for one package. Full speed is
 *       reached at {@link #MAX_AIR_PER_BLOCK} air per block, and extra compressor RPM can offset
 *       congestion up to the cap.</li>
 *   <li>At steady dispatch rate, packages in tube = send rate × tube length / speed. Substituting and
 *       solving gives busy-line speed = 4 × supply RPM / (tube length² × send rate): 2× send rate halves
 *       speed, 2× air doubles it, and 2× length quarters it. Live per-tick updates settle there without
 *       storing a send rate.</li>
 * </ul>
 * Keep the numbers round and the formulas in {@link PneumaticMath} simple when rebalancing.
 */
public final class PneumaticConstants {
    private PneumaticConstants() {}

    // ---- Pressure and speed -----------------------------------------------------------------

    /** Minimum air per block (supply RPM divided by tube length) needed to move packages at all. */
    public static final int MIN_AIR_PER_BLOCK = 1;

    /** Air per block at which one package reaches {@link #MAX_CARRIER_SPEED}. */
    public static final int MAX_AIR_PER_BLOCK = 64;

    /** Multiplier in {@code speed = factor × sqrt(air per block) / sqrt(packages in tube)}. */
    public static final int CARRIER_SPEED_FACTOR = 2;

    /** Maximum package speed in blocks per second, applied after the congestion divisor. */
    public static final int MAX_CARRIER_SPEED = 16;

    // ---- Compressor -------------------------------------------------------------------------

    /** Maximum useful speed (RPM) a single compressor contributes to its run's supply. */
    public static final int MAX_COMPRESSOR_RPM = 256;

    /** Create stress impact of the compressor (SU per RPM, standard Create convention). */
    public static final int COMPRESSOR_STRESS_IMPACT = 8;

    // ---- Package timing ---------------------------------------------------------------------

    /** How long a terminal waits before trying to send the next package (ticks). */
    public static final int DISPATCH_INTERVAL_TICKS = 10;

    /** Ticks a terminal waits between pulling packages from adjacent inventories (keeps inventories cheap). */
    public static final int TRANSFER_INTERVAL_TICKS = 10;

    /** Ticks between live run measurements on gauges and terminal goggles. */
    public static final int RUN_MEASURE_INTERVAL_TICKS = 5;

    // ---- Terminal defaults ------------------------------------------------------------------

    /** Number of package slots in a Pneumatic Terminal's single-door buffer. */
    public static final int TERMINAL_SLOTS = 1;
}
