package io.github.chargetracker.detect;

/**
 * What was found on an item.
 *
 * @param reading the charge count, or null for a broken item that has none, such as a sword
 * @param source the place on the item the count was read from
 * @param refill how the item is recharged, or null when it does not say
 * @param broken set when the item has to be repaired before it works again, otherwise null
 */
public record DetectedCharge(ChargeReading reading, Source source, Refill refill, Broken broken) {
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
