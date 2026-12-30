package com.tidecallers;

/**
 * Pure tide math. The tide is a function of world time only, so it never drifts
 * and needs no saved state.
 *
 * <ul>
 *   <li>Two high tides per Minecraft day (one cycle every {@link #PERIOD_TICKS}).</li>
 *   <li>Amplitude follows the moon: spring tides (full/new moon) swing {@link #SPRING_AMPLITUDE}
 *       blocks, neap tides (quarter moons) swing {@link #NEAP_AMPLITUDE}.</li>
 * </ul>
 */
public final class TideModel {
	public static final int DAY_TICKS = 24000;
	public static final double PERIOD_TICKS = DAY_TICKS / 2.0;
	public static final double SPRING_AMPLITUDE = 2.0;
	public static final double NEAP_AMPLITUDE = 0.5;
	/** Hard limit on how far the water surface may move from sea level, in blocks. */
	public static final int MAX_SHIFT = 2;

	private static final String[] MOON_NAMES = {
		"Full moon", "Waning gibbous", "Last quarter", "Waning crescent",
		"New moon", "Waxing crescent", "First quarter", "Waxing gibbous"
	};

	private TideModel() {}

	/** Moon position in the 8-day cycle as a continuous value in [0, 8); 0 = full, 4 = new. */
	public static double moonCycle(long time) {
		double days = Math.floorMod(time, 8L * DAY_TICKS) / (double) DAY_TICKS;
		return days;
	}

	/** Moon phase index 0-7, same numbering as vanilla (0 = full moon). */
	public static int moonPhase(long time) {
		return (int) Math.floor(moonCycle(time)) % 8;
	}

	public static String moonName(long time) {
		return MOON_NAMES[moonPhase(time)];
	}

	/** Current tidal range for this point in the lunar cycle, in blocks. Smoothly varies between neap and spring. */
	public static double amplitude(long time) {
		double strength = Math.abs(Math.cos(moonCycle(time) * Math.PI / 4.0));
		return NEAP_AMPLITUDE + (SPRING_AMPLITUDE - NEAP_AMPLITUDE) * strength;
	}

	/** Water surface offset from sea level in blocks (fractional). Positive = high tide. */
	public static double offset(long time) {
		double phase = 2.0 * Math.PI * Math.floorMod(time, (long) PERIOD_TICKS) / PERIOD_TICKS;
		return amplitude(time) * Math.sin(phase);
	}

	/** Ticks until the next high (peak) tide. */
	public static long ticksUntilHigh(long time) {
		long period = (long) PERIOD_TICKS;
		long peak = period / 4; // sin peaks a quarter of the way through the cycle
		return Math.floorMod(peak - time, period);
	}

	/**
	 * The "fill height" for a given offset: water should occupy every tidal cell with y below this value.
	 * At rest this equals the sea level (vanilla 63, so the ocean surface block is y=62).
	 */
	public static int fillHeight(int seaLevel, double offset) {
		int shift = (int) Math.round(offset);
		shift = Math.max(-MAX_SHIFT, Math.min(MAX_SHIFT, shift));
		return seaLevel + shift;
	}
}
