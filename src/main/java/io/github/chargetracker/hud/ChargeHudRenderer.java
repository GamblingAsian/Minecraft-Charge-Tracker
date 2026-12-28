package io.github.chargetracker.hud;

import io.github.chargetracker.config.ChargeTrackerConfig;
import io.github.chargetracker.config.ChargeTrackerConfig.Position;
import io.github.chargetracker.config.ConfigManager;
import io.github.chargetracker.detect.Broken;
import io.github.chargetracker.detect.ChargeReading;
import io.github.chargetracker.detect.Refill;
import io.github.chargetracker.track.ItemTrackingManager;
import io.github.chargetracker.track.TrackedItem;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

/** Draws the panel. Only reads the tracker's snapshot and never looks at the inventory itself. */
public final class ChargeHudRenderer implements HudElement {
	private static final int PADDING = 5;
	private static final int ROW_GAP = 5;
	private static final int LINE_GAP = 2;
	private static final int BAR_HEIGHT = 5;
	private static final int ICON_SIZE = 16;
	private static final int ICON_GAP = 4;
	private static final int MIN_TEXT_WIDTH = 90;
	private static final int MAX_TEXT_WIDTH = 160;
	/** Height of the vanilla status effect icons in the top right corner. */
	private static final int EFFECTS_HEIGHT = 52;
	/** Half the hotbar plus the offhand slot next to it. */
	private static final int HOTBAR_HALF_WIDTH = 91 + 29;
	private static final int HOTBAR_AREA_HEIGHT = 60;
	private static final int CHANGE_VISIBLE_TICKS = 30;
	private static final int BLINK_TICKS = 6;

	private static final int BACKGROUND = 0x101018;
	private static final int BORDER = 0x5B3FA8;
	private static final int TITLE = 0xC9A6FF;
	private static final int LABEL = 0xAAAAAA;
	private static final int DETAIL = 0xC5E7FF;
	private static final int BROKEN = 0xFF5555;
	private static final int WARNING = 0xA0D01818;
	private static final int BAR_BACKGROUND = 0x303038;

	private final ConfigManager configManager;
	private final ItemTrackingManager tracker;

	public ChargeHudRenderer(ConfigManager configManager, ItemTrackingManager tracker) {
		this.configManager = configManager;
		this.tracker = tracker;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		ChargeTrackerConfig config = configManager.get();
		List<TrackedItem> items = tracker.items();
		Minecraft client = Minecraft.getInstance();
		if (!config.enabled || items.isEmpty() || client.player == null || client.gui.hud.isHidden()
				|| client.getDebugOverlay().showDebugScreen() || client.gui.screen() instanceof MoveHudScreen) {
			return;
		}
		draw(graphics, config, items);
	}

	/** Area covered by the HUD, in GUI pixels. */
	record Bounds(float x, float y, float width, float height) {
		boolean contains(double pointX, double pointY) {
			return pointX >= x && pointX < x + width && pointY >= y && pointY < y + height;
		}
	}

	Bounds draw(GuiGraphicsExtractor graphics, ChargeTrackerConfig config, List<TrackedItem> items) {
		Minecraft client = Minecraft.getInstance();
		Font font = client.font;
		float textSize = config.textSize;
		int lineHeight = (int) Math.ceil(font.lineHeight * textSize);
		int iconWidth = config.showIcon ? ICON_SIZE + ICON_GAP : 0;
		int titleHeight = config.showTitle ? lineHeight + ROW_GAP : 0;

		boolean right = config.position == Position.TOP_RIGHT || config.position == Position.BOTTOM_RIGHT;
		boolean bottom = config.position == Position.BOTTOM_LEFT || config.position == Position.BOTTOM_RIGHT;
		int offsetY = config.offsetY;
		if (!config.customPosition && config.position == Position.TOP_RIGHT && !client.player.getActiveEffects().isEmpty()) {
			offsetY += EFFECTS_HEIGHT;
		}

		Component title = Component.translatable("chargetracker.hud.title");
		int textWidth = MIN_TEXT_WIDTH;
		for (TrackedItem item : items) {
			textWidth = Math.max(textWidth, scaledWidth(font, item.name(), textSize));
			if (item.broken() != null) {
				textWidth = Math.max(textWidth, scaledWidth(font, brokenText(item.broken()), textSize));
			}
			if (item.hasCharges()) {
				textWidth = Math.max(textWidth, scaledWidth(font, chargeText(item, config), textSize)
						+ scaledWidth(font, Component.literal(" +999"), textSize));
			}
			for (Detail detail : details(item)) {
				textWidth = Math.max(textWidth, scaledWidth(font, detail.text(), textSize));
			}
		}
		textWidth = Math.min(textWidth, Math.round(MAX_TEXT_WIDTH * Math.max(1.0f, textSize)));
		int contentWidth = iconWidth + textWidth;
		if (config.showTitle) {
			contentWidth = Math.max(contentWidth, scaledWidth(font, title, textSize));
		}
		int width = contentWidth + PADDING * 2;
		float x = right ? graphics.guiWidth() - config.offsetX - width * config.scale : config.offsetX;
		if (!config.customPosition && bottom && x < graphics.guiWidth() / 2f + HOTBAR_HALF_WIDTH
				&& x + width * config.scale > graphics.guiWidth() / 2f - HOTBAR_HALF_WIDTH) {
			// Narrow window or large scale: sit above the hotbar, health and food instead of covering them.
			offsetY = Math.max(offsetY, HOTBAR_AREA_HEIGHT);
		}

		// Show as many rows as fit on the screen, keeping one line free for "+N more".
		float availableHeight = (graphics.guiHeight() - offsetY - 4) / config.scale - PADDING * 2 - titleHeight;
		int count = 0;
		int rowsHeight = 0;
		while (count < Math.min(items.size(), config.maxItems)) {
			int next = rowsHeight + rowHeight(items.get(count), config, lineHeight) + ROW_GAP;
			if (count > 0 && next > availableHeight - lineHeight) {
				break;
			}
			rowsHeight = next;
			count++;
		}
		List<TrackedItem> visible = items.subList(0, count);
		int hiddenCount = items.size() - visible.size();

		int height = PADDING * 2 + titleHeight + rowsHeight - ROW_GAP
				+ (hiddenCount > 0 ? ROW_GAP + lineHeight : 0);

		float y = bottom ? graphics.guiHeight() - offsetY - height * config.scale : offsetY;
		// Stay on screen when the window is now smaller than when the position was chosen.
		x = Math.clamp(x, 0.0f, Math.max(0.0f, graphics.guiWidth() - width * config.scale));
		y = Math.clamp(y, 0.0f, Math.max(0.0f, graphics.guiHeight() - height * config.scale));

		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(config.scale, config.scale);

		if (config.showBackground) {
			graphics.fill(0, 0, width, height, color(BACKGROUND, config.opacity * 0.8f));
			graphics.outline(0, 0, width, height, color(BORDER, config.opacity));
		}

		int rowY = PADDING;
		if (config.showTitle) {
			drawText(graphics, font, title, PADDING, rowY, contentWidth, textSize, color(TITLE, config.opacity));
			rowY += titleHeight;
		}
		for (TrackedItem item : visible) {
			int rowHeight = rowHeight(item, config, lineHeight);
			drawRow(graphics, font, item, config, rowY, rowHeight, lineHeight, iconWidth, contentWidth - iconWidth);
			rowY += rowHeight + ROW_GAP;
		}
		if (hiddenCount > 0) {
			drawText(graphics, font, Component.translatable("chargetracker.hud.more", hiddenCount), PADDING, rowY,
					contentWidth, textSize, color(LABEL, config.opacity));
		}
		graphics.pose().popMatrix();
		return new Bounds(x, y, width * config.scale, height * config.scale);
	}

	/** An extra line below the charge count. */
	private record Detail(Component text, int rgb) {
	}

	private static List<Detail> details(TrackedItem item) {
		List<Detail> details = new ArrayList<>(2);
		if (item.secondsLeft() != TrackedItem.UNKNOWN && item.broken() == null && item.reading().current() > 0) {
			long minutes = item.secondsLeft() / 60;
			Component text = minutes < 1 ? Component.translatable("chargetracker.hud.time_short")
					: minutes < 60 ? Component.translatable("chargetracker.hud.time_minutes", minutes)
					: Component.translatable("chargetracker.hud.time_hours", minutes / 60, minutes % 60);
			details.add(new Detail(text, DETAIL));
		}
		Refill refill = item.charge().refill();
		if (item.refillItems() != TrackedItem.UNKNOWN && refill != null) {
			long charges = refill.chargesFor(item.refillItems());
			details.add(charges > 0
					? new Detail(Component.translatable("chargetracker.hud.refill", refill.itemName(), item.refillItems(),
							charges), DETAIL)
					: new Detail(Component.translatable("chargetracker.hud.refill_none", refill.itemName(),
							item.refillItems()), LABEL));
		}
		return details;
	}

	private static int rowHeight(TrackedItem item, ChargeTrackerConfig config, int lineHeight) {
		int lines = 1 + (item.broken() != null ? 1 : 0) + (item.hasCharges() ? 1 : 0) + details(item).size();
		int height = lines * (lineHeight + LINE_GAP) - LINE_GAP
				+ (config.showBar && item.hasCharges() && item.reading().hasLevel() ? LINE_GAP + BAR_HEIGHT : 0);
		return Math.max(height, config.showIcon ? ICON_SIZE : 0);
	}

	private void drawRow(GuiGraphicsExtractor graphics, Font font, TrackedItem item, ChargeTrackerConfig config,
			int y, int rowHeight, int lineHeight, int iconWidth, int textWidth) {
		int textX = PADDING + iconWidth;

		// Flashes until the item is recharged or repaired. All low items flash together.
		boolean flash = item.low() && tracker.ticks() / BLINK_TICKS % 2 == 0;
		if (flash) {
			graphics.fill(PADDING - 2, y - 2, textX + textWidth + 2, y + rowHeight + 2, WARNING);
		}

		if (config.showIcon) {
			graphics.item(item.stack(), PADDING, y + (rowHeight - ICON_SIZE) / 2);
		}
		// In inventory mode, a small mark on the panel edge shows which item is in hand.
		if (item.held() && config.mode == ChargeTrackerConfig.Mode.INVENTORY) {
			graphics.fill(1, y, 3, y + rowHeight, color(0xFFFFFF, config.opacity));
		}

		drawText(graphics, font, item.name(), textX, y, textWidth, config.textSize, color(0xFFFFFF, config.opacity));

		int nextY = y + lineHeight + LINE_GAP;
		if (item.broken() != null) {
			// White while the red flash is behind it, to stay readable.
			drawText(graphics, font, brokenText(item.broken()), textX, nextY, textWidth, config.textSize,
					color(flash ? 0xFFFFFF : BROKEN, config.opacity));
			nextY += lineHeight + LINE_GAP;
		}
		if (item.hasCharges()) {
			nextY = drawCharges(graphics, font, item, config, nextY, lineHeight, textX, textWidth);
		}
		for (Detail detail : details(item)) {
			drawText(graphics, font, detail.text(), textX, nextY, textWidth, config.textSize,
					color(detail.rgb(), config.opacity));
			nextY += lineHeight + LINE_GAP;
		}
	}

	/** Draws the charge count and its bar. Returns where the next line starts. */
	private int drawCharges(GuiGraphicsExtractor graphics, Font font, TrackedItem item, ChargeTrackerConfig config,
			int chargeY, int lineHeight, int textX, int textWidth) {
		ChargeReading reading = item.reading();
		int levelColor = color(ChargeLevel.of(reading).rgb(), config.opacity);
		Component charges = chargeText(item, config);
		drawText(graphics, font, charges, textX, chargeY, textWidth, config.textSize, levelColor);
		if (item.lastChange() != 0 && tracker.ticks() - item.changedAt() < CHANGE_VISIBLE_TICKS) {
			String change = (item.lastChange() > 0 ? " +" : " ") + item.lastChange();
			int changeX = textX + scaledWidth(font, charges, config.textSize);
			drawText(graphics, font, Component.literal(change), changeX, chargeY, textWidth, config.textSize,
					color(item.lastChange() > 0 ? 0x55FF55 : 0xFF5555, config.opacity));
		}

		int nextY = chargeY + lineHeight + LINE_GAP;
		// Without a known level there is nothing truthful to draw, so the bar is left out.
		if (config.showBar && reading.hasLevel()) {
			int barY = nextY;
			nextY += BAR_HEIGHT + LINE_GAP;
			graphics.fill(textX, barY, textX + textWidth, barY + BAR_HEIGHT, color(BAR_BACKGROUND, config.opacity));
			int filled = (int) Math.round((textWidth - 2) * reading.level());
			if (reading.current() > 0) {
				filled = Math.max(1, filled);
			}
			graphics.fill(textX + 1, barY + 1, textX + 1 + filled, barY + BAR_HEIGHT - 1, levelColor);
		}
		return nextY;
	}

	private static Component brokenText(Broken broken) {
		return broken.repairCost().isEmpty() ? Component.translatable("chargetracker.hud.broken")
				: Component.translatable("chargetracker.hud.broken_cost", broken.repairCost());
	}

	private static Component chargeText(TrackedItem item, ChargeTrackerConfig config) {
		ChargeReading reading = item.reading();
		if (!reading.hasMax()) {
			return config.showPercentage && reading.hasLevel()
					? Component.translatable("chargetracker.hud.charges_percent", reading.current(), reading.percent())
					: Component.translatable("chargetracker.hud.charges", reading.current());
		}
		return config.showPercentage
				? Component.translatable("chargetracker.hud.charges_max_percent", reading.current(), reading.max(),
						reading.percent())
				: Component.translatable("chargetracker.hud.charges_max", reading.current(), reading.max());
	}

	private static void drawText(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int maxWidth,
			float size, int color) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(size, size);
		graphics.text(font, fit(font, text, (int) (maxWidth / size)), 0, 0, color, true);
		graphics.pose().popMatrix();
	}

	private static FormattedCharSequence fit(Font font, Component text, int maxWidth) {
		if (font.width(text) <= maxWidth) {
			return text.getVisualOrderText();
		}
		String ellipsis = "...";
		FormattedText shortened = font.substrByWidth(text, Math.max(0, maxWidth - font.width(ellipsis)));
		return Language.getInstance().getVisualOrder(FormattedText.composite(shortened, FormattedText.of(ellipsis)));
	}

	private static int scaledWidth(Font font, Component text, float size) {
		return (int) Math.ceil(font.width(text) * size);
	}

	private static int color(int rgb, float opacity) {
		return Math.round(255 * opacity) << 24 | rgb;
	}
}
