package io.github.chargetracker.detect;

/** A charge count together with the place on the item it was read from. */
public record DetectedCharge(ChargeReading reading, Source source) {
	public enum Source {
		LORE("lore"),
		NAME("item name"),
		CUSTOM_DATA("custom data");

		private final String label;

		Source(String label) {
			this.label = label;
		}

		public String label() {
			return label;
		}
	}
}
