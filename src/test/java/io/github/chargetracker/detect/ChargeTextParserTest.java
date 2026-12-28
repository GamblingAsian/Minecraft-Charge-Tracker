package io.github.chargetracker.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ChargeTextParserTest {
	private static final long NONE = ChargeReading.UNKNOWN_MAX;
	private final ChargeTextParser parser = new ChargeTextParser(List.of("charges", "charge", "uses"), List.of());

	private static Optional<ChargeReading> reading(long current, long max) {
		return Optional.of(new ChargeReading(current, max));
	}

	private Optional<ChargeReading> lines(String... lines) {
		return parser.parseLines(Arrays.asList(lines));
	}

	@ParameterizedTest
	@CsvSource(delimiter = ';', value = {
			"Charges: 20;20;-1",
			"Charges: 20 / 25;20;25",
			"Charges: 899/999;899;999",
			"§7Charges: §a1,250§7/§a2,000;1250;2000",
			"&7Charges: &a5;5;-1",
			"ᴄʜᴀʀɢᴇꜱ: 12/40;12;40",
			"Ｃｈａｒｇｅｓ: ７;7;-1",
			"» Charges » 3/5;3;5",
			"⚡ Charges: [20/25] ⚡;20;25",
			"Charges - 4;4;-1",
			"Charges 4 of 10;4;10",
			"Charges Left: 0;0;-1",
			"Remaining Charges: 6;6;-1",
			"20/25 Charges;20;25",
			"(7 charges remaining);7;-1",
			"1 charge left;1;-1",
			"Uses: 3/8;3;8",
			"Charges: 20/25 (80%);20;25",
			"Charges: 5/10 ■■■■■□□□□□;5;10",
			"Damage: 7 | Charges: 3/9;3;9",
	})
	void readsChargeStatements(String line, long current, long max) {
		assertEquals(reading(current, max), lines("Some flavour text", line));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"Restores 5 charges", "+5 charges", "-5 Charges", "Charges: -5", "Charge: 50%", "Charge: 5s",
			"Charge Time: 5", "Charges: 1.5k", "Charges: 20.5", "Charges: ∞", "Charges: Unlimited",
			"Uses 20 mana", "Charges 3 nearby enemies", "Discharges: 5", "Durability: 20/25", "20/25",
			"Max Charges: 25", "Charges:", "Charges per hit: 2", "Charges: 99999999999999999999",
	})
	void ignoresEverythingElse(String line) {
		assertEquals(Optional.empty(), lines(line));
	}

	/** Lines from real server tooltips, with the glyphs that server's resource pack uses for bar and icons. */
	@ParameterizedTest
	@CsvSource({"800, 0, 25", "∞, 899, 50", "198, 120, 20", "1534, 1449, 150"})
	void readsServerTooltips(String durability, long charges, int gained) {
		String bar = " \uE154\uA96B\uE155\uA96D\uA8D3";
		assertEquals(reading(charges, NONE), lines("26 \uA8F4 STRENGTH", "",
				"Use 1 Trainer's Ash to Gain " + gained + " Charges", "24 RANGE", "1.6s COOLDOWN",
				durability + " DURABILITY" + bar, charges + "\uE114ᴄʜᴀʀɢᴇꜱ\uE116\uE115\uE113\uA96B\uE101", "REQ. \uA8F4 LV 15",
				"COLLECTOR: \uA425 1.000"));
	}

	@Test
	void combinesSeparateCapacityLine() {
		assertEquals(reading(20, 25), lines("Charges: 20", "Max Charges: 25"));
		assertEquals(reading(20, 25), lines("Charge capacity: 25", "Charges: 20"));
	}

	@Test
	void readsValueOnFollowingLine() {
		assertEquals(reading(20, 25), lines("Charges:", " 20 / 25"));
	}

	@Test
	void contradictingLinesGiveNoResult() {
		assertEquals(Optional.empty(), lines("Charges: 20", "Charges: 3/10"));
	}

	@Test
	void chargesOutrankUses() {
		assertEquals(reading(4, NONE), lines("Uses: 100", "Charges: 4"));
	}

	@Test
	void readsNamesOnlyWithKeyword() {
		assertEquals(reading(899, 999), parser.parseName("Splashdown Staff [899/999 Charges]"));
		assertEquals(reading(20, NONE), parser.parseName("Crystal Antler - 20 charges"));
		assertEquals(Optional.empty(), parser.parseName("Excalibur [20/25]"));
		assertEquals(Optional.empty(), parser.parseName("Crystal Antler"));
	}

	@Test
	void customPatternsWork() {
		ChargeTextParser custom = new ChargeTextParser(List.of(), List.of(
				Pattern.compile("energy (?<current>\\d+) \\| (?<max>\\d+)", Pattern.CASE_INSENSITIVE),
				Pattern.compile("ammo (?<current>\\w+)", Pattern.CASE_INSENSITIVE)));
		assertEquals(reading(5, 9), custom.parseLines(List.of("§bEnergy 5 | 9")));
		assertEquals(reading(7, NONE), custom.parseLines(List.of("Ammo 7")));
		assertEquals(Optional.empty(), custom.parseLines(List.of("Ammo full")));
	}

	@Test
	void percentageRoundsDownButNeverHidesTheLastCharge() {
		assertEquals(89, new ChargeReading(899, 999).percent());
		assertEquals(1, new ChargeReading(1, 999).percent());
		assertEquals(0, new ChargeReading(0, 999).percent());
		assertEquals(29, new ChargeReading(29, 100).percent());
		assertEquals(100, new ChargeReading(30, 25).percent());
	}
}
