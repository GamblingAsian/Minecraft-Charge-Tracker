package io.github.chargetracker.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class BrokenTest {
	@ParameterizedTest
	@ValueSource(strings = {
			"\uE123 ʙʀᴏᴋᴇɴ (25,000 ɢᴇᴍꜱ ᴛᴏ ʀᴇᴘᴀɪʀ)", "\uA8F4 BROKEN (25,000 GEMS TO REPAIR)",
			"§c❗ Broken (25,000 gems to repair)\uE101",
	})
	void readsServerLore(String line) {
		assertEquals(Optional.of(new Broken("25,000 gems")),
				Broken.parse(List.of("692 ᴄʜᴀʀɢᴇꜱ", "", "\uE122 ᴅᴇᴀᴛʜʙᴏᴜɴᴅ", line)));
	}

	@Test
	void readsLineWithoutPrice() {
		assertEquals(Optional.of(new Broken("")), Broken.parse(List.of("ʙʀᴏᴋᴇɴ")));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"", "Repairs broken weapons", "Broken Sword", "Unbroken", "Not broken", "ᴅᴇᴀᴛʜʙᴏᴜɴᴅ",
			"Broken when you die", "25,000 gems to repair",
	})
	void ignoresEverythingElse(String line) {
		assertEquals(Optional.empty(), Broken.parse(List.of(line)));
	}
}
