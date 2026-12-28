package io.github.chargetracker.detect;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An item that does nothing until it is repaired, from lore such as "BROKEN (25,000 GEMS TO REPAIR)".
 *
 * @param repairCost price as written in the lore, such as "25,000 gems", or empty when it is not stated
 */
public record Broken(String repairCost) {
	/** The whole line has to match, so "Repairs broken weapons" on another item is ignored. */
	private static final Pattern LORE = Pattern.compile(
			"^\\W*broken(?:\\s*\\(\\s*(\\d[^()]{0,31}?)\\s+to\\s+repair\\s*\\))?\\W*$", Pattern.CASE_INSENSITIVE);

	public static Optional<Broken> parse(List<String> loreLines) {
		for (String line : loreLines) {
			Matcher matcher = LORE.matcher(ChargeTextParser.fold(line));
			if (matcher.find()) {
				String cost = matcher.group(1);
				return Optional.of(new Broken(cost == null ? "" : cost.toLowerCase(Locale.ROOT)));
			}
		}
		return Optional.empty();
	}
}
