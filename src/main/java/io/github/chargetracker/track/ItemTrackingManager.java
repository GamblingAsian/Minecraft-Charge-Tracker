package io.github.chargetracker.track;

import io.github.chargetracker.config.ChargeTrackerConfig;
import io.github.chargetracker.config.ChargeTrackerConfig.FilterMode;
import io.github.chargetracker.config.ChargeTrackerConfig.Mode;
import io.github.chargetracker.config.ConfigManager;
import io.github.chargetracker.detect.ChargeDetector;
import io.github.chargetracker.detect.ChargeReading;
import io.github.chargetracker.detect.ChargeTextParser;
import io.github.chargetracker.detect.DetectedCharge;
import io.github.chargetracker.detect.Refill;
import io.github.chargetracker.detect.ServerText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Keeps the list of charge items up to date.
 *
 * <p>Once per tick it compares the object references of each stack and its text components with the
 * ones seen before. Components are immutable, so equal references mean nothing changed, and an item
 * is only parsed again when the server (or the player) really changed it.
 */
public final class ItemTrackingManager {
	private final ConfigManager configManager;
	private final ChargeDetector detector;
	private final ItemCounter counter = new ItemCounter();
	private final Map<String, UsageEstimator> usage = new HashMap<>();
	/** Names of broken items that were already warned about. Kept when changing servers, so it sounds once. */
	private final Set<String> knownBroken = new HashSet<>();
	private Consumer<Boolean> warningListener = empty -> { };
	private Slot[] slots = new Slot[0];
	private List<TrackedItem> items = List.of();
	private int selectedSlot = -1;
	private boolean dirty = true;
	private long ticks;

	public ItemTrackingManager(ConfigManager configManager, ChargeDetector detector) {
		this.configManager = configManager;
		this.detector = detector;
	}

	/** Called with false when an item gets low on charges, and with true when it is empty or broken. */
	public void setWarningListener(Consumer<Boolean> listener) {
		warningListener = listener;
	}

	/** Immutable snapshot for the renderer and the commands. */
	public List<TrackedItem> items() {
		return items;
	}

	public long ticks() {
		return ticks;
	}

	/** Forgets everything, for example when joining or leaving a server. */
	public void clear() {
		slots = new Slot[0];
		items = List.of();
		selectedSlot = -1;
		counter.clear();
		usage.clear();
		dirty = true;
	}

	/** Forces every item to be read again on the next update. */
	public void invalidate() {
		for (Slot slot : slots) {
			slot.stack = null;
		}
		dirty = true;
	}

	/** Reads all items again right now. */
	public void refresh(Minecraft client) {
		invalidate();
		update(client);
	}

	public void tick(Minecraft client) {
		ticks++;
		if (client.player == null) {
			if (!items.isEmpty() || slots.length > 0) {
				clear();
			}
			return;
		}
		if (configManager.get().enabled) {
			update(client);
		}
	}

	private void update(Minecraft client) {
		if (client.player == null) {
			clear();
			return;
		}

		Inventory inventory = client.player.getInventory();
		if (slots.length != inventory.getContainerSize()) {
			slots = new Slot[inventory.getContainerSize()];
			for (int i = 0; i < slots.length; i++) {
				slots[i] = new Slot();
			}
			dirty = true;
		}
		if (selectedSlot != inventory.getSelectedSlot()) {
			selectedSlot = inventory.getSelectedSlot();
			dirty = true;
		}

		// While a container is open, items can be swapped within a slot. That is not a charge change.
		boolean moving = client.gui.screen() instanceof AbstractContainerScreen<?>;
		if (configManager.get().mode == Mode.HELD) {
			updateSlot(inventory, selectedSlot, moving);
		} else {
			for (int i = 0; i < slots.length; i++) {
				updateSlot(inventory, i, moving);
			}
		}

		if (configManager.get().showRefill && counter.update(inventory)) {
			dirty = true;
		}
		if (dirty) {
			warnIfBroken();
			items = buildSnapshot();
			dirty = false;
		}
	}

	private void updateSlot(Inventory inventory, int index, boolean moving) {
		Slot slot = slots[index];
		ItemStack stack = inventory.getItem(index);
		if (slot.isCurrent(stack)) {
			slot.seenAt = ticks;
			return;
		}

		DetectedCharge before = slot.charge;
		Component nameBefore = slot.name;
		boolean continuous = slot.seenAt >= ticks - 1;

		slot.remember(stack);
		slot.seenAt = ticks;
		slot.charge = detector.detect(stack).orElse(null);
		slot.name = stack.isEmpty() ? null : ServerText.plainName(stack.getHoverName());
		slot.icon = slot.charge == null ? ItemStack.EMPTY : stack.copy();

		boolean sameItem = before != null && slot.charge != null && continuous && !moving
				&& before.reading() != null && slot.charge.reading() != null
				&& before.source() == slot.charge.source() && nameBefore.getString().equals(slot.name.getString());
		if (!sameItem) {
			slot.lastChange = 0;
		} else if (before.reading().current() != slot.charge.reading().current()) {
			slot.lastChange = slot.charge.reading().current() - before.reading().current();
			slot.changedAt = ticks;
			if (slot.lastChange < 0) {
				usage.computeIfAbsent(slot.name.getString(), name -> new UsageEstimator())
						.record(ticks, -slot.lastChange);
				warnIfLow(slot, before.reading());
			}
		}
		// Items without charges matter while something is broken, because one may be the repaired item.
		if (before != null || slot.charge != null || !knownBroken.isEmpty()) {
			dirty = true;
		}
	}

	/** Plays the warning once when the level is crossed, not on every use below it. */
	private void warnIfLow(Slot slot, ChargeReading before) {
		ChargeTrackerConfig config = configManager.get();
		ChargeReading now = slot.charge.reading();
		boolean empty = now.current() == 0;
		boolean becameLow = before.hasLevel() && isLow(config, now) && !isLow(config, before);
		if (config.lowWarning && (empty || becameLow) && passesFilter(config, slot)) {
			warningListener.accept(empty);
		}
	}

	/**
	 * Plays the warning once for each item that breaks.
	 *
	 * <p>Goes by name and not by slot, because items break on death, when the inventory is emptied and
	 * handed out again. An item is forgotten once it is seen in working order.
	 */
	private void warnIfBroken() {
		ChargeTrackerConfig config = configManager.get();
		Set<String> broken = new HashSet<>();
		Set<String> working = new HashSet<>();
		for (int i = 0; i < slots.length; i++) {
			Slot slot = slots[i];
			// In held mode the other slots are not kept up to date.
			if (slot.name == null || config.mode == Mode.HELD && i != selectedSlot) {
				continue;
			}
			if (slot.charge == null || slot.charge.broken() == null) {
				working.add(slot.name.getString());
			} else if (passesFilter(config, slot)) {
				broken.add(slot.name.getString());
			}
		}
		working.removeAll(broken);
		knownBroken.removeAll(working);
		if (knownBroken.addAll(broken) && config.lowWarning) {
			warningListener.accept(true);
		}
	}

	private static boolean isLow(ChargeTrackerConfig config, ChargeReading reading) {
		return reading.current() == 0 || reading.hasLevel() && reading.level() <= config.warnPercent / 100.0;
	}

	private List<TrackedItem> buildSnapshot() {
		ChargeTrackerConfig config = configManager.get();
		List<TrackedItem> result = new ArrayList<>();
		for (int i = 0; i < slots.length; i++) {
			Slot slot = slots[i];
			if (slot.charge == null || (config.mode == Mode.HELD && i != selectedSlot)) {
				continue;
			}
			ChargeReading reading = slot.charge.reading();
			boolean broken = slot.charge.broken() != null;
			if (!config.showZeroCharges && !broken && reading.current() == 0) {
				continue;
			}
			if (!passesFilter(config, slot)) {
				continue;
			}
			Refill refill = slot.charge.refill();
			long refillItems = config.showRefill && refill != null ? counter.count(refill.key()) : TrackedItem.UNKNOWN;
			UsageEstimator estimator = config.showTimeLeft ? usage.get(slot.name.getString()) : null;
			long secondsLeft = estimator == null || reading == null ? TrackedItem.UNKNOWN
					: estimator.secondsLeft(reading.current()).orElse(TrackedItem.UNKNOWN);
			result.add(new TrackedItem(i, slot.icon, slot.name, slot.charge, i == selectedSlot, slot.lastChange,
					slot.changedAt, refillItems, secondsLeft,
					config.lowWarning && (broken || isLow(config, reading))));
		}
		return List.copyOf(result);
	}

	private static boolean passesFilter(ChargeTrackerConfig config, Slot slot) {
		if (config.filterMode == FilterMode.ALL) {
			return true;
		}
		String name = ChargeTextParser.normalize(slot.name.getString());
		String id = BuiltInRegistries.ITEM.getKey(slot.icon.getItem()).toString();
		boolean listed = config.filterItems.stream()
				.map(ChargeTextParser::normalize)
				.anyMatch(entry -> !entry.isEmpty() && (name.contains(entry) || id.equals(entry)));
		return listed == (config.filterMode == FilterMode.ONLY_LISTED);
	}

	/** What was last seen in one inventory slot. */
	private static final class Slot {
		private ItemStack stack;
		private Object lore;
		private Object customName;
		private Object itemName;
		private Object customData;

		private DetectedCharge charge;
		private Component name;
		private ItemStack icon = ItemStack.EMPTY;
		private long lastChange;
		private long changedAt;
		private long seenAt = -1;

		boolean isCurrent(ItemStack other) {
			return stack == other
					&& lore == other.get(DataComponents.LORE)
					&& customName == other.get(DataComponents.CUSTOM_NAME)
					&& itemName == other.get(DataComponents.ITEM_NAME)
					&& customData == other.get(DataComponents.CUSTOM_DATA);
		}

		void remember(ItemStack other) {
			stack = other;
			lore = other.get(DataComponents.LORE);
			customName = other.get(DataComponents.CUSTOM_NAME);
			itemName = other.get(DataComponents.ITEM_NAME);
			customData = other.get(DataComponents.CUSTOM_DATA);
		}
	}
}
