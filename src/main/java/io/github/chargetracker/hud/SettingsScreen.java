package io.github.chargetracker.hud;

import com.mojang.serialization.Codec;
import io.github.chargetracker.config.ChargeTrackerConfig;
import io.github.chargetracker.config.ChargeTrackerConfig.AutoUpdate;
import io.github.chargetracker.config.ChargeTrackerConfig.Mode;
import io.github.chargetracker.config.ChargeTrackerConfig.Position;
import io.github.chargetracker.config.ConfigManager;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

/** All HUD settings as buttons and sliders, in the style of the vanilla options. */
public final class SettingsScreen extends OptionsSubScreen {
	/** Sliders for scale, text size and opacity move in steps of 5%. */
	private static final int PERCENT_STEP = 5;

	private final ConfigManager configManager;
	private final Supplier<Screen> moveScreen;

	public SettingsScreen(Screen parent, ConfigManager configManager, Supplier<Screen> moveScreen) {
		super(parent, Minecraft.getInstance().options, Component.translatable("chargetracker.settings.title"));
		this.configManager = configManager;
		this.moveScreen = moveScreen;
	}

	@Override
	protected void addOptions() {
		ChargeTrackerConfig config = configManager.get();
		list.addSmall(List.of(
				Button.builder(Component.translatable("chargetracker.settings.move"),
						button -> minecraft.gui.setScreen(moveScreen.get())).build(),
				Button.builder(Component.translatable("chargetracker.settings.reset"), button -> {
					configManager.update(ChargeTrackerConfig::resetHud);
					minecraft.gui.setScreen(new SettingsScreen(lastScreen, configManager, moveScreen));
				}).build()));

		list.addHeader(Component.translatable("chargetracker.settings.display"));
		list.addSmall(
				flag("enabled", config.enabled, (c, value) -> c.enabled = value),
				choice("mode", Mode.class, config.mode, (c, value) -> c.mode = value),
				choice("position", Position.class, config.position, ChargeTrackerConfig::moveToCorner),
				percent("scale", ChargeTrackerConfig.MIN_SCALE, ChargeTrackerConfig.MAX_SCALE, config.scale,
						(c, value) -> c.scale = value),
				percent("text_size", ChargeTrackerConfig.MIN_TEXT_SIZE, ChargeTrackerConfig.MAX_TEXT_SIZE,
						config.textSize, (c, value) -> c.textSize = value),
				percent("opacity", ChargeTrackerConfig.MIN_OPACITY, 1.0f, config.opacity,
						(c, value) -> c.opacity = value),
				number("max_items", 1, ChargeTrackerConfig.MAX_ITEMS, config.maxItems, Integer::toString,
						(c, value) -> c.maxItems = value),
				flag("zero_charges", config.showZeroCharges, (c, value) -> c.showZeroCharges = value),
				flag("background", config.showBackground, (c, value) -> c.showBackground = value),
				flag("title", config.showTitle, (c, value) -> c.showTitle = value),
				flag("bar", config.showBar, (c, value) -> c.showBar = value),
				flag("icon", config.showIcon, (c, value) -> c.showIcon = value),
				flag("percentage", config.showPercentage, (c, value) -> c.showPercentage = value),
				flag("refill", config.showRefill, (c, value) -> c.showRefill = value),
				flag("time_left", config.showTimeLeft, (c, value) -> c.showTimeLeft = value));

		list.addHeader(Component.translatable("chargetracker.settings.warning"));
		list.addSmall(
				flag("low_warning", config.lowWarning, (c, value) -> c.lowWarning = value),
				number("warn_percent", 1, ChargeTrackerConfig.MAX_WARN_PERCENT, config.warnPercent,
						value -> value + "%", (c, value) -> c.warnPercent = value),
				flag("warning_sound", config.warningSound, (c, value) -> c.warningSound = value));

		list.addHeader(Component.translatable("chargetracker.settings.updates"));
		list.addSmall(choice("auto_update", AutoUpdate.class, config.autoUpdate, (c, value) -> c.autoUpdate = value));
	}

	@Override
	public void removed() {
		super.removed();
		// Sliders only change the live settings while they move, so they are saved here.
		configManager.update(config -> { });
	}

	private OptionInstance<Boolean> flag(String name, boolean value, BiConsumer<ChargeTrackerConfig, Boolean> setter) {
		return OptionInstance.createBoolean(key(name), value,
				newValue -> configManager.update(config -> setter.accept(config, newValue)));
	}

	private <E extends Enum<E>> OptionInstance<E> choice(String name, Class<E> type, E value,
			BiConsumer<ChargeTrackerConfig, E> setter) {
		Codec<E> codec = Codec.STRING.xmap(text -> Enum.valueOf(type, text), Enum::name);
		return new OptionInstance<>(key(name), OptionInstance.noTooltip(),
				(caption, option) -> Component.translatable(key(name) + "." + option.name().toLowerCase(Locale.ROOT)),
				new OptionInstance.Enum<>(List.of(type.getEnumConstants()), codec), value,
				newValue -> configManager.update(config -> setter.accept(config, newValue)));
	}

	private OptionInstance<Integer> percent(String name, float min, float max, float value,
			BiConsumer<ChargeTrackerConfig, Float> setter) {
		return number(name, toSteps(min), toSteps(max), toSteps(value), steps -> steps * PERCENT_STEP + "%",
				(config, steps) -> setter.accept(config, steps * PERCENT_STEP / 100.0f));
	}

	private OptionInstance<Integer> number(String name, int min, int max, int value, IntFunction<String> format,
			BiConsumer<ChargeTrackerConfig, Integer> setter) {
		return new OptionInstance<>(key(name), OptionInstance.noTooltip(),
				(caption, option) -> Component.translatable("options.generic_value", caption, format.apply(option)),
				new OptionInstance.IntRange(min, max), Math.clamp(value, min, max),
				newValue -> setter.accept(configManager.get(), newValue));
	}

	private static int toSteps(float value) {
		return Math.round(value * 100.0f / PERCENT_STEP);
	}

	private static String key(String name) {
		return "chargetracker.option." + name;
	}
}
