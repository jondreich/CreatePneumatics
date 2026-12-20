package com.jondreich.createpneumatics.pneumatic;

/**
 * Every tunable number for the pneumatic system lives here.
 *
 * <p>All values are whole numbers in builder-friendly units:
 * <ul>
 *   <li><b>AIR</b> – pressure units. AIR is a property of a whole pipe run, not of a single pipe cell.</li>
 *   <li><b>pipe / block</b> – one straight pressurized brass tube block.</li>
 *   <li><b>RPM</b> – Create rotation speed; 128 RPM is "full speed".</li>
 *   <li><b>speed</b> – blocks travelled per second (20 game ticks = 1 second).</li>
 * </ul>
 *
 * <h2>How the model feels in practice</h2>
 * <ul>
 *   <li>A run of <b>10 pipes</b> holds at most 10 × 10 = <b>100 AIR</b>.</li>
 *   <li>One compressor at full speed (128 RPM) adds 4 AIR/s per pipe × 10 pipes = <b>40 AIR/s</b>,
 *       so it fills an empty 10-pipe run in 2.5 seconds.</li>
 *   <li>At 64 RPM it adds 20 AIR/s, at 32 RPM 10 AIR/s — half speed, half the air.</li>
 *   <li>RPM also sets the pressure a run settles at: 128 RPM holds 10 AIR/pipe (9 blocks/s),
 *       64 RPM 6 AIR/pipe (5 blocks/s), 32 RPM 4 AIR/pipe (3 blocks/s). Air above that, or all of it
 *       once the compressors stop, bleeds away at 2 AIR/s per pipe.</li>
 *   <li>Pressure density is AIR per pipe: 2 AIR/pipe is the bare minimum (1 block/s),
 *       10 AIR/pipe is the maximum (9 blocks/s). Below 2 AIR/pipe there is not enough pressure
 *       and carriers will not launch.</li>
 *   <li>Sending one carrier 10 blocks costs 5 + 10 = 15 AIR. A single 128 RPM compressor can
 *       therefore sustain about 40 / 15 ≈ 2–3 carriers per second over that run.</li>
 * </ul>
 * Keep the numbers round and the formulas in {@link PneumaticMath} simple when rebalancing.
 */
public final class PneumaticConstants {
    private PneumaticConstants() {}

    // ---- Pressure storage -------------------------------------------------------------------

    /** Maximum AIR a single pipe block can hold (run capacity = this × number of pipes). */
    public static final int MAX_AIR_PER_PIPE = 10;

    /** Minimum pressure density needed to move carriers at all (AIR per pipe). */
    public static final int MIN_AIR_PER_PIPE = 2;
    /** AIR per second a run loses, per pipe, while above the pressure its compressors hold it at. */
    public static final int BLEED_AIR_PER_PIPE_PER_SECOND = 2;

    // ---- Compressor -------------------------------------------------------------------------

    /** Compressor speed (RPM) that counts as 100% output. Faster than this is clamped to 100%. */
    public static final int COMPRESSOR_FULL_RPM = 128;

    /** AIR per second added to the whole run, per pipe, at 100% compressor output. */
    public static final int AIR_PER_PIPE_PER_SECOND_AT_FULL_RPM = 4;

    /** Create stress impact of the compressor (SU per RPM, standard Create convention). */
    public static final int COMPRESSOR_STRESS_IMPACT = 8;

    // ---- Carriers and speed -----------------------------------------------------------------

    /** Fixed AIR cost of launching one carrier into the tubes. */
    public static final int AIR_COST_PER_CARRIER = 5;

    /** Additional AIR cost for every pipe block a carrier passes through (charged at launch). */
    public static final int AIR_COST_PER_BLOCK_TRAVELED = 1;

    /** Carrier speed at exactly {@link #MIN_AIR_PER_PIPE} AIR per pipe. */
    public static final int MIN_CARRIER_SPEED = 1;

    /** Carrier speed at (or above) {@link #MAX_AIR_PER_PIPE} AIR per pipe. */
    public static final int MAX_CARRIER_SPEED = 9;

    /** Maximum pipe cells a route search will explore, as a safety valve against huge networks. */
    public static final int MAX_ROUTE_LENGTH = 256;

    /** Maximum pipe cells in a single run; larger runs are rejected rather than half-scanned. */
    public static final int MAX_NETWORK_PIPES = 4096;

    // ---- Carrier timing ---------------------------------------------------------------------

    /** How long a carrier waits at a terminal before trying to send the next package (ticks). */
    public static final int DISPATCH_INTERVAL_TICKS = 10;

    /** Ticks a terminal waits between pulling packages from adjacent inventories (keeps inventories cheap). */
    public static final int TRANSFER_INTERVAL_TICKS = 10;

    /** Ticks between pressure updates while a compressor ticks. */
    public static final int PRESSURE_UPDATE_INTERVAL_TICKS = 1;

    // ---- Terminal defaults ------------------------------------------------------------------

    /** Number of package slots in a Pneumatic Terminal's single-door buffer. */
    public static final int TERMINAL_SLOTS = 1;
}
