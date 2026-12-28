package io.github.chargetracker.hud;

import io.github.chargetracker.detect.ChargeReading;

/** Colour of a charge count and its bar. */
public enum ChargeLevel {
	HIGH(0x55FF55),
	MEDIUM(0xFFFF55),
	LOW(0xFF5555),
	EMPTY(0x888888),
	/** Neither a capacity nor a bar is known, so no level can be given. */
	UNKNOWN(0xFFFFFF);

	private final int rgb;

	ChargeLevel(int rgb) {
		this.rgb = rgb;
	}

	public int rgb() {
		return rgb;
	}

	public static ChargeLevel of(ChargeReading reading) {
		if (reading.current() == 0) {
			return EMPTY;
		}
		if (!reading.hasLevel()) {
			return UNKNOWN;
		}
		int percent = reading.percent();
		return percent >= 70 ? HIGH : percent >= 30 ? MEDIUM : LOW;
	}
}
