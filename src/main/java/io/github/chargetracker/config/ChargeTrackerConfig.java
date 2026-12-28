package io.github.chargetracker.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** All settings, stored as JSON. Field names are the JSON keys. */
public final class ChargeTrackerConfig {
	public static final float MIN_SCALE = 0.5f;
	public static final float MAX_SCALE = 3.0f;
	public static final float MIN_TEXT_SIZE = 0.5f;
	public static final float MAX_TEXT_SIZE = 2.0f;
	public static final float MIN_OPACITY = 0.1f;
	public static final int MAX_OFFSET = 4000;
	public static final int MAX_ITEMS = 41;
	public static final int MAX_WARN_PERCENT = 50;

	public enum Mode { HELD, INVENTORY }

	public enum Position { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

	public enum FilterMode { ALL, ONLY_LISTED, EXCEPT_LISTED }

	/** INSTALL downloads new versions, NOTIFY only mentions them, OFF makes no network requests. */
	public enum AutoUpdate { INSTALL, NOTIFY, OFF }

	// HUD settings
	public boolean enabled = true;
	public Mode mode = Mode.HELD;
	public Position position = Position.TOP_LEFT;
	public int offsetX = 4;
	public int offsetY = 4;
	/** Set when the HUD was dragged, so that it stays exactly there instead of avoiding the hotbar by itself. */
	public boolean customPosition = false;
	public float scale = 1.0f;
	public float textSize = 1.0f;
	public float opacity = 0.8f;
	/** The dark panel and its border. */
	public boolean showBackground = false;
	public boolean showTitle = true;
	public boolean showBar = true;
	public boolean showIcon = true;
	public boolean showPercentage = false;
	public boolean showZeroCharges = true;
	public boolean showRefill = true;
	public boolean showTimeLeft = true;
	public int maxItems = 8;
	public boolean lowWarning = true;
	public int warnPercent = 10;
	public boolean warningSound = true;

	// Which items to track
	public FilterMode filterMode = FilterMode.ALL;
	public List<String> filterItems = new ArrayList<>();

	public AutoUpdate autoUpdate = AutoUpdate.INSTALL;

	// Detection rules
	public List<String> chargeKeywords = new ArrayList<>(List.of("charges", "charge", "uses"));
	public List<String> customPatterns = new ArrayList<>();

	/** Moves the HUD to a corner. After dragging, the old distances make no sense there and are reset. */
	public void moveToCorner(Position corner) {
		if (customPosition) {
			ChargeTrackerConfig defaults = new ChargeTrackerConfig();
			offsetX = defaults.offsetX;
			offsetY = defaults.offsetY;
			customPosition = false;
		}
		position = corner;
	}

	/** Restores every HUD setting. Item filters, detection rules and the update setting are kept. */
	public void resetHud() {
		ChargeTrackerConfig defaults = new ChargeTrackerConfig();
		enabled = defaults.enabled;
		mode = defaults.mode;
		position = defaults.position;
		offsetX = defaults.offsetX;
		offsetY = defaults.offsetY;
		customPosition = defaults.customPosition;
		scale = defaults.scale;
		textSize = defaults.textSize;
		opacity = defaults.opacity;
		showBackground = defaults.showBackground;
		showTitle = defaults.showTitle;
		showBar = defaults.showBar;
		showIcon = defaults.showIcon;
		showPercentage = defaults.showPercentage;
		showZeroCharges = defaults.showZeroCharges;
		showRefill = defaults.showRefill;
		showTimeLeft = defaults.showTimeLeft;
		maxItems = defaults.maxItems;
		lowWarning = defaults.lowWarning;
		warnPercent = defaults.warnPercent;
		warningSound = defaults.warningSound;
	}

	/** Repairs missing or out-of-range values, for example after a manual edit of the file. */
	public void sanitize() {
		ChargeTrackerConfig defaults = new ChargeTrackerConfig();
		mode = Objects.requireNonNullElse(mode, defaults.mode);
		position = Objects.requireNonNullElse(position, defaults.position);
		filterMode = Objects.requireNonNullElse(filterMode, defaults.filterMode);
		autoUpdate = Objects.requireNonNullElse(autoUpdate, defaults.autoUpdate);
		offsetX = Math.clamp(offsetX, 0, MAX_OFFSET);
		offsetY = Math.clamp(offsetY, 0, MAX_OFFSET);
		scale = clamp(scale, MIN_SCALE, MAX_SCALE, defaults.scale);
		textSize = clamp(textSize, MIN_TEXT_SIZE, MAX_TEXT_SIZE, defaults.textSize);
		opacity = clamp(opacity, MIN_OPACITY, 1.0f, defaults.opacity);
		maxItems = Math.clamp(maxItems, 1, MAX_ITEMS);
		warnPercent = Math.clamp(warnPercent, 1, MAX_WARN_PERCENT);
		filterItems = clean(filterItems, defaults.filterItems);
		chargeKeywords = clean(chargeKeywords, defaults.chargeKeywords);
		customPatterns = clean(customPatterns, defaults.customPatterns);
	}

	private static float clamp(float value, float min, float max, float fallback) {
		return Float.isFinite(value) ? Math.clamp(value, min, max) : fallback;
	}

	private static List<String> clean(List<String> values, List<String> fallback) {
		if (values == null) {
			return fallback;
		}
		List<String> result = new ArrayList<>();
		for (String value : values) {
			if (value != null && !value.isBlank()) {
				result.add(value);
			}
		}
		return result;
	}
}
