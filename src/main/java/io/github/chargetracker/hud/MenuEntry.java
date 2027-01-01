package io.github.chargetracker.hud;

import static io.github.chargetracker.hud.MenuHook.button;
import static io.github.chargetracker.hud.MenuHook.choice;
import static io.github.chargetracker.hud.MenuHook.heading;
import static io.github.chargetracker.hud.MenuHook.number;
import static io.github.chargetracker.hud.MenuHook.toggle;

import io.github.chargetracker.ChargeTrackerClient;
import io.github.chargetracker.config.ChargeTrackerConfig;
import io.github.chargetracker.config.ChargeTrackerConfig.AutoUpdate;
import io.github.chargetracker.config.ChargeTrackerConfig.Mode;
import io.github.chargetracker.config.ChargeTrackerConfig.Position;
import io.github.chargetracker.config.ConfigManager;
import io.github.chargetracker.hud.ChargeHudRenderer.Bounds;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** This mod's page in the MineBounds Mod Menu. Only loaded when that mod is installed. */
public final class MenuEntry implements Supplier<Map<String, Object>> {
	private static Bounds drawn = new Bounds(0, 0, 0, 0);

	@Override
	public Map<String, Object> get() {
		ConfigManager manager = ChargeTrackerClient.configManager();
		// Saving also makes the tracker re-read every item, so it happens once per change and not while dragging.
		return MenuHook.page(() -> manager.update(config -> { }), MenuHook.hud(() -> c().enabled, MenuEntry::draw,
				MenuEntry::move, steps -> c().scale = MenuHook.resized(c().scale, steps, ChargeTrackerConfig.MIN_SCALE,
						ChargeTrackerConfig.MAX_SCALE)), List.of(
				toggle("Show HUD", () -> c().enabled, value -> c().enabled = value),
				choice("Items", List.of("Held item", "Whole inventory"), () -> c().mode.ordinal(),
						value -> c().mode = Mode.values()[value]),
				choice("Corner", List.of("Top left", "Top right", "Bottom left", "Bottom right"),
						() -> c().position.ordinal(), value -> c().moveToCorner(Position.values()[value])),
				number("Size", 50, 300, 5, "%", () -> Math.round(c().scale * 100), value -> c().scale = value / 100f),
				number("Text size", 50, 200, 5, "%", () -> Math.round(c().textSize * 100),
						value -> c().textSize = value / 100f),
				number("Opacity", 10, 100, 5, "%", () -> Math.round(c().opacity * 100),
						value -> c().opacity = value / 100f),
				number("Most items", 1, ChargeTrackerConfig.MAX_ITEMS, 1, "", () -> c().maxItems,
						value -> c().maxItems = value),
				toggle("Empty items", () -> c().showZeroCharges, value -> c().showZeroCharges = value),
				toggle("Background", () -> c().showBackground, value -> c().showBackground = value),
				toggle("Title", () -> c().showTitle, value -> c().showTitle = value),
				toggle("Charge bar", () -> c().showBar, value -> c().showBar = value),
				toggle("Item icon", () -> c().showIcon, value -> c().showIcon = value),
				toggle("Percentage", () -> c().showPercentage, value -> c().showPercentage = value),
				toggle("Refill items", () -> c().showRefill, value -> c().showRefill = value),
				toggle("Time left", () -> c().showTimeLeft, value -> c().showTimeLeft = value),
				heading("Low charge and broken warning"),
				toggle("Warning", () -> c().lowWarning, value -> c().lowWarning = value),
				number("Warn at", 1, ChargeTrackerConfig.MAX_WARN_PERCENT, 1, "%", () -> c().warnPercent,
						value -> c().warnPercent = value),
				toggle("Warning sound", () -> c().warningSound, value -> c().warningSound = value),
				heading("Other"),
				choice("Auto update", List.of("Install", "Only tell me", "Off"), () -> c().autoUpdate.ordinal(),
						value -> c().autoUpdate = AutoUpdate.values()[value]),
				button("Reset HUD settings", () -> c().resetHud())));
	}

	private static ChargeTrackerConfig c() {
		return ChargeTrackerClient.configManager().get();
	}

	private static float[] draw(GuiGraphicsExtractor graphics) {
		drawn = ChargeTrackerClient.renderer().draw(graphics, c(), MoveHudScreen.itemsToShow(ChargeTrackerClient.tracker()));
		return new float[] {drawn.x(), drawn.y(), drawn.width(), drawn.height()};
	}

	private static void move(double x, double y) {
		var window = Minecraft.getInstance().getWindow();
		MoveHudScreen.place(c(), drawn, window.getGuiScaledWidth(), window.getGuiScaledHeight(), x, y);
	}
}
