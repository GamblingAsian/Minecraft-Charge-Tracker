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
 * @param refillItems carried items that can recharge this one, or {@link #UNKNOWN}
 * @param secondsLeft estimated seconds of continued use, or {@link #UNKNOWN}
 * @param warnedAt   tracker tick at which the charges became low or empty, or {@link #NEVER}
 */
public record TrackedItem(int slot, ItemStack stack, Component name, DetectedCharge charge, boolean held,
		long lastChange, long changedAt, long refillItems, long secondsLeft, long warnedAt) {
	public static final long UNKNOWN = -1;
	public static final long NEVER = Long.MIN_VALUE / 2;

	public ChargeReading reading() {
		return charge.reading();
	}
}
