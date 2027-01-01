package io.github.chargetracker.hud;

import io.github.chargetracker.config.ChargeTrackerConfig;
import io.github.chargetracker.config.ChargeTrackerConfig.Position;
import io.github.chargetracker.config.ConfigManager;
import io.github.chargetracker.detect.ChargeReading;
import io.github.chargetracker.detect.DetectedCharge;
import io.github.chargetracker.hud.ChargeHudRenderer.Bounds;
import io.github.chargetracker.track.ItemTrackingManager;
import io.github.chargetracker.track.TrackedItem;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A see-through screen for dragging the HUD with the mouse. */
public final class MoveHudScreen extends Screen {
	private static final int OUTLINE = 0xFFFFFFFF;
	private static final int OUTLINE_DRAGGING = 0xFF55FF55;

	private final ConfigManager configManager;
	private final ItemTrackingManager tracker;
	private final ChargeHudRenderer renderer;
	private Bounds bounds = new Bounds(0, 0, 0, 0);
	private boolean dragging;
	private double grabX;
	private double grabY;

	public MoveHudScreen(ConfigManager configManager, ItemTrackingManager tracker, ChargeHudRenderer renderer) {
		super(Component.translatable("chargetracker.move.title"));
		this.configManager = configManager;
		this.tracker = tracker;
		this.renderer = renderer;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics) {
		// No blur or darkening, so that the game stays visible while choosing a place.
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		super.extractRenderState(graphics);
		bounds = renderer.draw(graphics, configManager.get(), itemsToShow(tracker));
		graphics.outline(Math.round(bounds.x()), Math.round(bounds.y()), Math.round(bounds.width()),
				Math.round(bounds.height()), dragging ? OUTLINE_DRAGGING : OUTLINE);
		if (!dragging) {
			graphics.centeredText(font, Component.translatable("chargetracker.move.help"), width / 2, height / 2 + 20,
					0xFFFFFFFF);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.isLeftMouse() && bounds.contains(event.x(), event.y())) {
			dragging = true;
			grabX = event.x() - bounds.x();
			grabY = event.y() - bounds.y();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
		if (!dragging) {
			return super.mouseDragged(event, deltaX, deltaY);
		}
		place(configManager.get(), bounds, width, height, event.x() - grabX, event.y() - grabY);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging && event.isLeftMouse()) {
			stopDragging();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public void removed() {
		if (dragging) {
			stopDragging();
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Stores the place as a distance from the nearest corner, so it still fits after resizing the window. */
	static void place(ChargeTrackerConfig config, Bounds bounds, int width, int height, double wantedX, double wantedY) {
		double x = Math.clamp(wantedX, 0.0, Math.max(0.0, width - bounds.width()));
		double y = Math.clamp(wantedY, 0.0, Math.max(0.0, height - bounds.height()));
		boolean right = x + bounds.width() / 2 > width / 2.0;
		boolean bottom = y + bounds.height() / 2 > height / 2.0;

		config.customPosition = true;
		config.position = bottom
				? right ? Position.BOTTOM_RIGHT : Position.BOTTOM_LEFT
				: right ? Position.TOP_RIGHT : Position.TOP_LEFT;
		config.offsetX = (int) Math.round(right ? width - bounds.width() - x : x);
		config.offsetY = (int) Math.round(bottom ? height - bounds.height() - y : y);
	}

	private void stopDragging() {
		dragging = false;
		// The place is already set. This saves it once per drag instead of on every mouse movement.
		configManager.update(config -> { });
	}

	/** The tracked items, or something to drag when there are none. */
	static List<TrackedItem> itemsToShow(ItemTrackingManager tracker) {
		return tracker.items().isEmpty() ? List.of(example()) : tracker.items();
	}

	private static TrackedItem example() {
		return new TrackedItem(0, new ItemStack(Items.BLAZE_ROD), Component.translatable("chargetracker.move.example"),
				new DetectedCharge(new ChargeReading(75, 100), DetectedCharge.Source.LORE, null, null), 0, 0,
				TrackedItem.UNKNOWN, TrackedItem.UNKNOWN, false);
	}
}
