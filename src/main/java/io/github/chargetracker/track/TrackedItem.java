package io.github.chargetracker.track;

import io.github.chargetracker.detect.Broken;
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
 * @param refillItems carried items that can recharge this one, or {@link #UNKNOWN}
 * @param secondsLeft estimated seconds of continued use, or {@link #UNKNOWN}
 * @param low        whether the row flashes because the charges are low or empty, or the item is broken
 */
public record TrackedItem(int slot, ItemStack stack, Component name, DetectedCharge charge, boolean held,
		long lastChange, long changedAt, long refillItems, long secondsLeft, boolean low) {
	public static final long UNKNOWN = -1;

	/** Null for a broken item without charges, see {@link #hasCharges}. */
	public ChargeReading reading() {
		return charge.reading();
	}

	public boolean hasCharges() {
		return charge.reading() != null;
	}

	/** Null unless the item is broken. */
	public Broken broken() {
		return charge.broken();
	}
}
