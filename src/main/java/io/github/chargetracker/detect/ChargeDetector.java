package io.github.chargetracker.detect;

import io.github.chargetracker.ChargeTrackerClient;
import io.github.chargetracker.config.ConfigManager;
import io.github.chargetracker.detect.DetectedCharge.Source;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/**
 * Reads the charge count of an item stack. Never changes the stack.
 *
 * <p>Lore comes first because it is what the server shows the player, then the item name, then
 * custom data. Vanilla durability is deliberately not treated as charges.
 */
public final class ChargeDetector {
	private static final int MAX_LOGGED_ITEMS = 30;

	private final ConfigManager configManager;
	private final Set<String> logged = new HashSet<>();
	private ChargeTextParser parser;
	private int parserRevision = -1;

	public ChargeDetector(ConfigManager configManager) {
		this.configManager = configManager;
	}

	/** Empty when the item has no readable charge count and is not broken either. */
	public Optional<DetectedCharge> detect(ItemStack stack) {
		if (stack.isEmpty()) {
			return Optional.empty();
		}

		ChargeTextParser text = parser();
		Optional<ChargeReading> lore = text.parseLines(loreLines(stack));
		Optional<ChargeReading> data = Optional.empty();
		CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
		if (customData != null && !customData.isEmpty()) {
			data = NbtChargeReader.read(customData.copyTag());
		}

		Refill refill = Refill.parse(loreLines(stack)).orElse(null);
		Broken broken = Broken.parse(loreLines(stack)).orElse(null);
		if (lore.isPresent()) {
			return Optional.of(new DetectedCharge(
					withServerLevel(withMaxFrom(lore.get(), data), stack, text), Source.LORE, refill, broken));
		}
		Optional<ChargeReading> name = text.parseName(stack.getHoverName().getString());
		if (name.isPresent()) {
			return Optional.of(new DetectedCharge(withMaxFrom(name.get(), data), Source.NAME, refill, broken));
		}
		if (data.isEmpty()) {
			logUnreadable(stack, text);
			return broken == null ? Optional.empty()
					: Optional.of(new DetectedCharge(null, Source.LORE, refill, broken));
		}
		return data.map(reading -> new DetectedCharge(reading, Source.CUSTOM_DATA, refill, broken));
	}

	/** Notes lore that mentions charges but could not be read, which is what a bug report needs. */
	private void logUnreadable(ItemStack stack, ChargeTextParser text) {
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore == null || logged.size() >= MAX_LOGGED_ITEMS || !logged.add(stack.getHoverName().getString())) {
			return;
		}
		for (Component line : lore.lines()) {
			if (text.mentionsKeyword(line.getString())) {
				ChargeTrackerClient.LOGGER.info("No charge count read from: {}", escape(line.toString()));
			}
		}
	}

	/** Makes invisible and custom characters readable in the log. */
	public static String escape(String text) {
		StringBuilder result = new StringBuilder(text.length());
		for (char c : text.toCharArray()) {
			if (c >= ' ' && c <= '~') {
				result.append(c);
			} else {
				result.append(String.format("\\u%04X", (int) c));
			}
		}
		return result.toString();
	}

	/** Takes the capacity from custom data, but only if both sources agree on the current count. */
	private static ChargeReading withMaxFrom(ChargeReading reading, Optional<ChargeReading> data) {
		if (!reading.hasMax() && data.isPresent() && data.get().current() == reading.current()) {
			return data.get();
		}
		return reading;
	}

	/** Without a stated capacity, uses the bar that the server draws on the charge line, if there is one. */
	private static ChargeReading withServerLevel(ChargeReading reading, ItemStack stack, ChargeTextParser text) {
		if (reading.hasLevel()) {
			return reading;
		}
		for (Component line : stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) {
			OptionalDouble level = ServerText.barLevel(line);
			if (level.isPresent() && text.parseLines(List.of(line.getString())).equals(Optional.of(reading))) {
				return reading.withLevel(level.getAsDouble());
			}
		}
		return reading;
	}

	public static List<String> loreLines(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		if (lore == null) {
			return List.of();
		}
		List<String> lines = new ArrayList<>();
		for (Component line : lore.lines()) {
			lines.addAll(line.getString().lines().toList());
		}
		return lines;
	}

	private ChargeTextParser parser() {
		if (parser == null || parserRevision != configManager.revision()) {
			parser = new ChargeTextParser(configManager.get().chargeKeywords, configManager.compiledPatterns());
			parserRevision = configManager.revision();
		}
		return parser;
	}
}
