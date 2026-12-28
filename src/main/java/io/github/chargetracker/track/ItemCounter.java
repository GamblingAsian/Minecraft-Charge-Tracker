package io.github.chargetracker.track;

import io.github.chargetracker.detect.Refill;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Counts carried items by name. Names are only read again for slots whose stack was replaced. */
final class ItemCounter {
	private ItemStack[] stacks = new ItemStack[0];
	private int[] counts = new int[0];
	private String[] names = new String[0];
	private Map<String, Long> totals = Map.of();

	/** Returns true when any count may have changed. */
	boolean update(Inventory inventory) {
		int size = inventory.getContainerSize();
		boolean changed = false;
		if (stacks.length != size) {
			stacks = new ItemStack[size];
			counts = new int[size];
			names = new String[size];
			changed = true;
		}
		for (int i = 0; i < size; i++) {
			ItemStack stack = inventory.getItem(i);
			if (stacks[i] != stack) {
				stacks[i] = stack;
				names[i] = stack.isEmpty() ? "" : Refill.keyOf(stack.getHoverName().getString());
				counts[i] = stack.getCount();
				changed = true;
			} else if (counts[i] != stack.getCount()) {
				counts[i] = stack.getCount();
				changed = true;
			}
		}
		if (changed) {
			totals = new HashMap<>();
			for (int i = 0; i < size; i++) {
				if (!stacks[i].isEmpty()) {
					totals.merge(names[i], (long) counts[i], Long::sum);
				}
			}
		}
		return changed;
	}

	long count(String key) {
		return totals.getOrDefault(key, 0L);
	}

	void clear() {
		stacks = new ItemStack[0];
		totals = Map.of();
	}
}
