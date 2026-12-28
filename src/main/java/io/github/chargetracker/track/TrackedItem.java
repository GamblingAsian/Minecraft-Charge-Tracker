package io.github.chargetracker.track;

import io.github.chargetracker.detect.ChargeReading;
import io.github.chargetracker.detect.DetectedCharge;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * One item as shown on the HUD.
 *
 * @param stack      copy of the item, used only to draw its icon
 * @param lastChange charges gained (positive) or used (negative) in the latest change, or 0
 * @param changedAt  tracker tick of that change
 */
public record TrackedItem(int slot, ItemStack stack, Component name, DetectedCharge charge, boolean held,
		long lastChange, long changedAt) {
	public ChargeReading reading() {
		return charge.reading();
	}
}
