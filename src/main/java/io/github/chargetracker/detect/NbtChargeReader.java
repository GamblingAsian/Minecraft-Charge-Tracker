package io.github.chargetracker.detect;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/**
 * Finds charge counts in an item's {@code minecraft:custom_data}, which is where server plugins
 * keep their own values (Bukkit plugins use a nested {@code PublicBukkitValues} compound).
 */
public final class NbtChargeReader {
	private static final int MAX_DEPTH = 6;

	private static final Set<String> CURRENT_KEYS = Set.of("charges", "currentcharges", "chargesleft",
			"chargesremaining", "remainingcharges", "chargecount", "itemcharges", "usesleft", "usesremaining",
			"remaininguses");
	private static final Set<String> MAX_KEYS = Set.of("maxcharges", "maxcharge", "maximumcharges", "chargesmax",
			"chargecapacity", "maxuses");
	private static final Set<String> NESTED_CURRENT_KEYS = Set.of("current", "amount", "value", "remaining", "left");
	private static final Set<String> NESTED_MAX_KEYS = Set.of("max", "maximum", "capacity");

	private NbtChargeReader() {
	}

	/** Empty when there is no charge value, or when several different values make it unclear which is right. */
	public static Optional<ChargeReading> read(CompoundTag tag) {
		Set<Long> currents = new LinkedHashSet<>();
		Set<Long> maxima = new LinkedHashSet<>();
		collect(tag, 0, currents, maxima);
		if (currents.size() != 1) {
			return Optional.empty();
		}
		long max = maxima.size() == 1 ? maxima.iterator().next() : ChargeReading.UNKNOWN_MAX;
		return Optional.of(new ChargeReading(currents.iterator().next(), max));
	}

	private static void collect(CompoundTag tag, int depth, Set<Long> currents, Set<Long> maxima) {
		for (Map.Entry<String, Tag> entry : tag.entrySet()) {
			String key = normalizeKey(entry.getKey());
			Tag value = entry.getValue();
			if (value instanceof CompoundTag nested) {
				if (key.equals("charges")) {
					addMatching(nested, NESTED_CURRENT_KEYS, currents);
					addMatching(nested, NESTED_MAX_KEYS, maxima);
				}
				if (depth < MAX_DEPTH) {
					collect(nested, depth + 1, currents, maxima);
				}
			} else if (CURRENT_KEYS.contains(key)) {
				wholeNumber(value).ifPresent(currents::add);
			} else if (MAX_KEYS.contains(key)) {
				wholeNumber(value).ifPresent(maxima::add);
			}
		}
	}

	private static void addMatching(CompoundTag tag, Set<String> keys, Set<Long> target) {
		for (Map.Entry<String, Tag> entry : tag.entrySet()) {
			if (keys.contains(normalizeKey(entry.getKey()))) {
				wholeNumber(entry.getValue()).ifPresent(target::add);
			}
		}
	}

	/** "myplugin:max_charges" and "maxCharges" both become "maxcharges". */
	private static String normalizeKey(String key) {
		String path = key.substring(key.lastIndexOf(':') + 1);
		return path.replaceAll("[_\\-. ]", "").toLowerCase(Locale.ROOT);
	}

	private static OptionalLong wholeNumber(Tag tag) {
		if (tag instanceof NumericTag number) {
			double value = number.doubleValue();
			return value >= 0 && value == Math.rint(value) && value < 1.0e15
					? OptionalLong.of(number.longValue()) : OptionalLong.empty();
		}
		if (tag instanceof StringTag string && string.value().matches("\\d{1,15}")) {
			return OptionalLong.of(Long.parseLong(string.value()));
		}
		return OptionalLong.empty();
	}
}
