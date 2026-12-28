package io.github.chargetracker.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RefillTest {
	@Test
	void readsServerLore() {
		assertEquals(Optional.of(new Refill(1, "Trainer's Ash", 25)),
				Refill.parse(List.of("24 RANGE", "Use 1 Trainer's Ash to Gain 25 Charges")));
		assertEquals(Optional.of(new Refill(2, "Mystic Ash", 1500)),
				Refill.parse(List.of("§bUse 2 Mystic Ash to gain 1,500 charges")));
		assertEquals(Optional.empty(), Refill.parse(List.of("Use 20 mana", "Restores charges when clicked onto a")));
	}

	@Test
	void countsOnlyWholeUses() {
		assertEquals(150, new Refill(2, "Mystic Ash", 50).chargesFor(7));
	}

	@Test
	void namesMatchDespiteDecoration() {
		assertEquals(new Refill(1, "Trainer's Ash", 25).key(), Refill.keyOf("\uA8F4 §aTRAINER’S  ASH"));
	}
}
