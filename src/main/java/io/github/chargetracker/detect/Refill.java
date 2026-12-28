package io.github.chargetracker.detect;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How an item is recharged, from lore such as "Use 1 Mystic Ash to Gain 50 Charges".
 *
 * @param itemsPerUse items used up at once
 * @param itemName    name of the refill item, as written in the lore
 * @param charges     charges gained at once
 */
public record Refill(long itemsPerUse, String itemName, long charges) {
	private static final Pattern LORE = Pattern.compile(
			"^\\W*use (\\d{1,6}) (.{1,48}?) to gain (\\d{1,9}|\\d{1,3}(?:,\\d{3})+) charges?\\W*$",
			Pattern.CASE_INSENSITIVE);

	public static Optional<Refill> parse(List<String> loreLines) {
		for (String line : loreLines) {
			Matcher matcher = LORE.matcher(ChargeTextParser.fold(line));
			if (matcher.find()) {
				long perUse = Long.parseLong(matcher.group(1));
				long charges = Long.parseLong(matcher.group(3).replace(",", ""));
				if (perUse > 0 && charges > 0) {
					return Optional.of(new Refill(perUse, matcher.group(2).trim(), charges));
				}
			}
		}
		return Optional.empty();
	}

	/** Charges that the given number of refill items is worth. */
	public long chargesFor(long items) {
		return items / itemsPerUse * charges;
	}

	public String key() {
		return keyOf(itemName);
	}

	/** Form in which names are compared, ignoring case, decoration and the kind of apostrophe. */
	public static String keyOf(String name) {
		return ChargeTextParser.normalize(name).replaceAll("['’`´]", "").replaceAll("\\s+", " ").trim();
	}
}
