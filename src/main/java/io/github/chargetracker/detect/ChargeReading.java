package io.github.chargetracker.detect;

/**
 * A charge count found on an item.
 *
 * @param current charges left
 * @param max     capacity, or {@link #UNKNOWN_MAX} when the item does not state one
 * @param level   how full the item is, from 0 to 1, or {@link #UNKNOWN_LEVEL}
 */
public record ChargeReading(long current, long max, double level) {
	public static final long UNKNOWN_MAX = -1;
	public static final double UNKNOWN_LEVEL = -1;

	public ChargeReading {
		if (current < 0) {
			throw new IllegalArgumentException("Negative charge count: " + current);
		}
		if (max <= 0) {
			max = UNKNOWN_MAX;
		} else {
			level = Math.min(1.0, (double) current / max);
		}
	}

	public ChargeReading(long current, long max) {
		this(current, max, UNKNOWN_LEVEL);
	}

	/** Adds a level sent by the server, for items that show a bar but no capacity. */
	public ChargeReading withLevel(double serverLevel) {
		return new ChargeReading(current, max, serverLevel);
	}

	public boolean hasMax() {
		return max != UNKNOWN_MAX;
	}

	public boolean hasLevel() {
		return level != UNKNOWN_LEVEL;
	}

	/** Whole percentage, rounded down, except that a non-empty item never shows 0%. */
	public int percent() {
		int percent = (int) Math.floor(level * 100.0 + 1.0e-9);
		return current > 0 ? Math.max(1, percent) : 0;
	}
}
