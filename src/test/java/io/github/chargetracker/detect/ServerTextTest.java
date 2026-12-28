package io.github.chargetracker.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ServerTextTest {
	private static final String BAR = "\uA96B";
	private static final String OTHER_BAR = "\uA96D";
	/** 46 of 255, as the server sends it for a Splashdown Staff with 899 charges. */
	private static final int PARTIAL = 0x2E86A5;
	private static final double PARTIAL_LEVEL = 46 / 255.0;

	private static MutableComponent text(String text, int rgb) {
		return Component.literal(text).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(rgb)));
	}

	/** The component layout of a Minebounds charge line, with the given bar. */
	private static Component chargeLine(Component bar) {
		return Component.empty()
				.append(text("899", 0xBBFFFF))
				.append(Component.literal("\uE114"))
				.append(text("ᴄʜᴀʀɢᴇꜱ", 0x55FFFF))
				.append(Component.literal("\uE116\uE115\uE113"))
				.append(bar)
				.append(Component.literal("\uE101"));
	}

	private static void assertLevel(double expected, Component line) {
		assertEquals(expected, ServerText.barLevel(line).orElseThrow(), 1.0e-9);
	}

	private static void assertNoBar(Component line) {
		assertTrue(ServerText.barLevel(line).isEmpty(), () -> "Read a bar level from " + line);
	}

	@ParameterizedTest
	@CsvSource({
			"FF86A5, 255",
			"FE86A5, 254",
			"8086A5, 128",
			"2E86A5, 46",
			"0186A5, 1",
			"0086A5, 0"
	})
	void readsFullPartialAndEmptyBars(String color, int red) {
		int rgb = Integer.parseInt(color, 16);
		assertLevel(red / 255.0, chargeLine(text(BAR, rgb)));
		assertLevel(red / 255.0, chargeLine(text(OTHER_BAR, rgb)));
	}

	@ParameterizedTest
	@ValueSource(ints = {128, 129, 130, 131, 132, 133, 134, 135})
	void acceptsEveryPalette(int green) {
		assertLevel(PARTIAL_LEVEL, chargeLine(text(BAR, 46 << 16 | green << 8 | 165)));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"2E7FA5", // green just below the palettes
			"2E88A5", // green just above the palettes
			"2E86A4", // blue just below the marker
			"2E86A6", // blue just above the marker
			"A5862E", // red and blue swapped
			"000000",
			"FFFFFF",
			"55FFFF"
	})
	void ignoresUnexpectedColours(String color) {
		assertNoBar(chargeLine(text(BAR, Integer.parseInt(color, 16))));
	}

	/** The bars were A96B and A96D until the server's pack of 2026-12-28 moved them to A96C and A96E. */
	@ParameterizedTest
	@ValueSource(strings = {"\uA96B", "\uA96C", "\uA96D", "\uA96E"})
	void readsBarsThatThePackMoved(String bar) {
		assertLevel(PARTIAL_LEVEL, chargeLine(text(bar, PARTIAL)));
	}

	@Test
	void ignoresAbilityBoxes() {
		// One row high, in the first colour, as the server sends it.
		assertNoBar(chargeLine(text("\uA96B", 46 << 16 | 128 + (1 << 3) << 8 | 165)));
	}

	@ParameterizedTest
	@ValueSource(strings = {"\uE101", "\u2588", "|||||", "899", " "})
	void ignoresUnexpectedSymbols(String symbol) {
		assertNoBar(chargeLine(text(symbol, PARTIAL)));
	}

	@Test
	void ignoresBarsWithoutColour() {
		assertNoBar(chargeLine(Component.literal(BAR)));
	}

	@Test
	void ignoresLinesWithoutBar() {
		assertNoBar(Component.empty());
		assertNoBar(Component.literal("Charges: 20 / 25"));
	}

	@Test
	void needsColourAndSymbolOnTheSameText() {
		assertNoBar(Component.empty().append(text("899", PARTIAL)).append(text(BAR, 0xFFFFFF)));
	}

	@Test
	void findsBarSymbolWithinLongerText() {
		assertLevel(PARTIAL_LEVEL, chargeLine(text("\uE113" + BAR + "\uE101", PARTIAL)));
	}

	@Test
	void skipsUnexpectedBarBeforeRealOne() {
		assertLevel(PARTIAL_LEVEL, Component.empty().append(text(BAR, 0xFFFFFF)).append(text(BAR, PARTIAL)));
	}

	@Test
	void usesInheritedColourUnlessOverridden() {
		assertLevel(PARTIAL_LEVEL, text("", PARTIAL).append(Component.literal(BAR)));
		assertNoBar(text("", PARTIAL).append(text(BAR, 0xFFFFFF)));
	}
}
