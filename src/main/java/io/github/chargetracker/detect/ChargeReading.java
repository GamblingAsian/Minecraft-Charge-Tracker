package io.github.chargetracker.detect;

/**
 * A charge count found on an item.
 *
 * @param current charges left
 * @param max     capacity, or {@link #UNKNOWN_MAX} when the item does not state one
 */
public record ChargeReading(long current, long max) {
	public static final long UNKNOWN_MAX = -1;

	public ChargeReading {
		if (current < 0) {
			throw new IllegalArgumentException("Negative charge count: " + current);
		}
		if (max <= 0) {
			max = UNKNOWN_MAX;
		}
	}

	public static ChargeReading of(long current) {
		return new ChargeReading(current, UNKNOWN_MAX);
	}

	public boolean hasMax() {
		return max != UNKNOWN_MAX;
	}

	/** Share of the capacity that is left, from 0 to 1. Only meaningful when {@link #hasMax()} is true. */
	public double fraction() {
		return hasMax() ? Math.min(1.0, (double) current / max) : 0.0;
	}

	/** Whole percentage, rounded down, except that a non-empty item never shows 0%. */
	public int percent() {
		int percent = (int) Math.floor(fraction() * 100.0 + 1.0e-9);
		return current > 0 ? Math.max(1, percent) : 0;
	}
}
