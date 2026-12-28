package io.github.chargetracker.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class NbtChargeReaderTest {
	@Test
	void readsPluginValues() {
		CompoundTag values = new CompoundTag();
		values.putInt("myplugin:charges", 20);
		values.putString("myplugin:max_charges", "25");
		CompoundTag root = new CompoundTag();
		root.put("PublicBukkitValues", values);
		assertEquals(Optional.of(new ChargeReading(20, 25)), NbtChargeReader.read(root));
	}

	@Test
	void readsNestedChargesCompound() {
		CompoundTag charges = new CompoundTag();
		charges.putInt("current", 3);
		charges.putInt("max", 9);
		CompoundTag root = new CompoundTag();
		root.put("charges", charges);
		assertEquals(Optional.of(new ChargeReading(3, 9)), NbtChargeReader.read(root));
	}

	@Test
	void ignoresUnclearValues() {
		CompoundTag conflicting = new CompoundTag();
		conflicting.putInt("a:charges", 1);
		conflicting.putInt("b:charges", 2);
		assertEquals(Optional.empty(), NbtChargeReader.read(conflicting));

		CompoundTag unusable = new CompoundTag();
		unusable.putDouble("charges", 2.5);
		unusable.putInt("remaining_charges", -1);
		unusable.putInt("max_charges", 10);
		assertEquals(Optional.empty(), NbtChargeReader.read(unusable));
	}
}
