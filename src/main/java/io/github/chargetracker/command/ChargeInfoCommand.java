package io.github.chargetracker.command;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.github.chargetracker.ChargeTrackerClient;
import io.github.chargetracker.config.ChargeTrackerConfig;
import io.github.chargetracker.config.ChargeTrackerConfig.AutoUpdate;
import io.github.chargetracker.config.ChargeTrackerConfig.FilterMode;
import io.github.chargetracker.config.ChargeTrackerConfig.Mode;
import io.github.chargetracker.config.ChargeTrackerConfig.Position;
import io.github.chargetracker.config.ConfigManager;
import io.github.chargetracker.detect.ChargeDetector;
import io.github.chargetracker.detect.ChargeReading;
import io.github.chargetracker.hud.ChargeLevel;
import io.github.chargetracker.track.ItemTrackingManager;
import io.github.chargetracker.track.TrackedItem;
import io.github.chargetracker.update.UpdateManager;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/** The client-side {@code /chargeinfo} command. Nothing here is sent to the server. */
public final class ChargeInfoCommand {
	private static final int INSPECT_CHAT_LIMIT = 400;

	private final ConfigManager configManager;
	private final ItemTrackingManager tracker;
	private final UpdateManager updates;
	private final Runnable openMoveScreen;
	private final Runnable openSettings;

	public ChargeInfoCommand(ConfigManager configManager, ItemTrackingManager tracker, UpdateManager updates,
			Runnable openMoveScreen, Runnable openSettings) {
		this.configManager = configManager;
		this.tracker = tracker;
		this.updates = updates;
		this.openMoveScreen = openMoveScreen;
		this.openSettings = openSettings;
	}

	public void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(literal("chargeinfo")
				.executes(this::refresh)
				.then(literal("toggle").executes(this::toggle))
				.then(literal("mode").executes(this::switchMode)
						.then(literal("held").executes(context -> setMode(context, Mode.HELD)))
						.then(literal("inventory").executes(context -> setMode(context, Mode.INVENTORY))))
				.then(literal("move").executes(context -> {
					openMoveScreen.run();
					return 1;
				}))
				.then(literal("settings").executes(context -> {
					openSettings.run();
					return 1;
				}))
				.then(literal("reset").executes(this::reset))
				.then(literal("reload").executes(this::reload))
				.then(literal("inspect").executes(this::inspect))
				.then(literal("update").executes(context -> {
					feedback(context, Component.translatable("chargetracker.update.checking"));
					updates.updateNow(message -> feedback(context, message));
					return 1;
				}))
				.then(settings())
				.then(filter()));
	}

	private LiteralArgumentBuilder<FabricClientCommandSource> settings() {
		LiteralArgumentBuilder<FabricClientCommandSource> position = literal("position");
		for (Position value : Position.values()) {
			position.then(literal(lower(value)).executes(context ->
					change(context, "position", lower(value), config -> config.moveToCorner(value))));
		}
		LiteralArgumentBuilder<FabricClientCommandSource> autoUpdate = literal("auto_update");
		for (AutoUpdate value : AutoUpdate.values()) {
			autoUpdate.then(literal(lower(value)).executes(context ->
					change(context, "auto_update", lower(value), config -> config.autoUpdate = value)));
		}
		return literal("set")
				.then(position)
				.then(autoUpdate)
				.then(decimal("scale", ChargeTrackerConfig.MIN_SCALE, ChargeTrackerConfig.MAX_SCALE,
						(config, value) -> config.scale = value))
				.then(decimal("text_size", ChargeTrackerConfig.MIN_TEXT_SIZE, ChargeTrackerConfig.MAX_TEXT_SIZE,
						(config, value) -> config.textSize = value))
				.then(decimal("opacity", ChargeTrackerConfig.MIN_OPACITY, 1.0f,
						(config, value) -> config.opacity = value))
				.then(integer("offset_x", 0, ChargeTrackerConfig.MAX_OFFSET, (config, value) -> config.offsetX = value))
				.then(integer("offset_y", 0, ChargeTrackerConfig.MAX_OFFSET, (config, value) -> config.offsetY = value))
				.then(integer("max_items", 1, ChargeTrackerConfig.MAX_ITEMS, (config, value) -> config.maxItems = value))
				.then(flag("refill", (config, value) -> config.showRefill = value))
				.then(flag("time_left", (config, value) -> config.showTimeLeft = value))
				.then(flag("low_warning", (config, value) -> config.lowWarning = value))
				.then(flag("warning_sound", (config, value) -> config.warningSound = value))
				.then(integer("warn_percent", 1, ChargeTrackerConfig.MAX_WARN_PERCENT,
						(config, value) -> config.warnPercent = value))
				.then(flag("background", (config, value) -> config.showBackground = value))
				.then(flag("title", (config, value) -> config.showTitle = value))
				.then(flag("bar", (config, value) -> config.showBar = value))
				.then(flag("icon", (config, value) -> config.showIcon = value))
				.then(flag("percentage", (config, value) -> config.showPercentage = value))
				.then(flag("zero_charges", (config, value) -> config.showZeroCharges = value));
	}

	private LiteralArgumentBuilder<FabricClientCommandSource> filter() {
		LiteralArgumentBuilder<FabricClientCommandSource> filter = literal("filter").executes(this::showFilter);
		for (FilterMode mode : FilterMode.values()) {
			filter.then(literal(lower(mode)).executes(context -> {
				update(context, config -> config.filterMode = mode);
				return showFilter(context);
			}));
		}
		return filter
				.then(literal("add").then(argument("item", StringArgumentType.greedyString())
						.suggests((context, builder) -> {
							tracker.items().forEach(item -> builder.suggest(item.name().getString()));
							return builder.buildFuture();
						})
						.executes(this::addFilter)))
				.then(literal("remove").then(argument("item", StringArgumentType.greedyString())
						.suggests((context, builder) -> {
							configManager.get().filterItems.forEach(builder::suggest);
							return builder.buildFuture();
						})
						.executes(this::removeFilter)))
				.then(literal("clear").executes(context -> {
					update(context, config -> config.filterItems.clear());
					return showFilter(context);
				}));
	}

	private int refresh(CommandContext<FabricClientCommandSource> context) {
		tracker.refresh(context.getSource().getClient());
		List<TrackedItem> items = tracker.items();
		Mode mode = configManager.get().mode;
		if (items.isEmpty()) {
			feedback(context, Component.translatable(mode == Mode.HELD
					? "chargetracker.command.none_held" : "chargetracker.command.none_inventory"));
			return 0;
		}
		feedback(context, Component.translatable("chargetracker.command.refreshed", items.size()));
		for (TrackedItem item : items) {
			MutableComponent line = Component.literal(" - ").append(item.name()).append(": ");
			if (item.broken() != null) {
				line.append(Component.translatable("chargetracker.hud.broken").withStyle(ChatFormatting.RED))
						.append(item.hasCharges() ? ", " : "");
			}
			if (!item.hasCharges()) {
				context.getSource().sendFeedback(line);
				continue;
			}
			ChargeReading reading = item.reading();
			String count = reading.current() + (reading.hasMax() ? " / " + reading.max() : "")
					+ (reading.hasLevel() ? " (" + reading.percent() + "%)" : "");
			context.getSource().sendFeedback(line
					.append(Component.literal(count).withColor(ChargeLevel.of(reading).rgb())));
		}
		return items.size();
	}

	private int toggle(CommandContext<FabricClientCommandSource> context) {
		update(context, config -> config.enabled = !config.enabled);
		feedback(context, Component.translatable(configManager.get().enabled
				? "chargetracker.command.enabled" : "chargetracker.command.disabled"));
		return 1;
	}

	private int switchMode(CommandContext<FabricClientCommandSource> context) {
		return setMode(context, configManager.get().mode == Mode.HELD ? Mode.INVENTORY : Mode.HELD);
	}

	private int setMode(CommandContext<FabricClientCommandSource> context, Mode mode) {
		update(context, config -> config.mode = mode);
		feedback(context, Component.translatable("chargetracker.command.mode." + lower(mode)));
		return 1;
	}

	private int reset(CommandContext<FabricClientCommandSource> context) {
		update(context, ChargeTrackerConfig::resetHud);
		feedback(context, Component.translatable("chargetracker.command.reset"));
		return 1;
	}

	private int reload(CommandContext<FabricClientCommandSource> context) {
		if (!configManager.load()) {
			context.getSource().sendError(Component.translatable("chargetracker.command.reload_failed"));
			return 0;
		}
		feedback(context, Component.translatable("chargetracker.command.reloaded"));
		return 1;
	}

	/** Shows what the client can see on the held item, which is what a custom pattern has to match. */
	private int inspect(CommandContext<FabricClientCommandSource> context) {
		ItemStack stack = context.getSource().getPlayer().getInventory().getSelectedItem();
		if (stack.isEmpty()) {
			context.getSource().sendError(Component.translatable("chargetracker.command.inspect_empty"));
			return 0;
		}

		inspectLine(context, "Item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
		inspectLine(context, "Name", stack.getHoverName().getString());
		List<String> lore = ChargeDetector.loreLines(stack);
		for (int i = 0; i < lore.size(); i++) {
			inspectLine(context, "Lore " + (i + 1), lore.get(i));
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		// Server tooltips often use invisible glyphs and custom fonts, so the log gets the exact data.
		ItemLore rawLore = stack.get(DataComponents.LORE);
		if (rawLore != null) {
			rawLore.lines().forEach(line -> ChargeTrackerClient.LOGGER.info("[inspect] raw lore: {}", ChargeDetector.escape(line.toString())));
		}
		inspectLine(context, "Custom data", data == null ? "none" : data.copyTag().toString());
		inspectLine(context, "Detected", new ChargeDetector(configManager).detect(stack)
				.map(charge -> (charge.broken() != null ? "broken, " : "") + (charge.reading() == null
						? "no charge count" : charge.reading().current()
						+ (charge.reading().hasMax() ? " / " + charge.reading().max() : ", maximum unknown")
						+ (charge.reading().hasLevel() ? ", " + charge.reading().percent() + "%" : "")
						+ " (from " + charge.source().label() + ")"))
				.orElse("no reliable charge count"));
		return 1;
	}

	private static void inspectLine(CommandContext<FabricClientCommandSource> context, String label, String value) {
		ChargeTrackerClient.LOGGER.info("[inspect] {}: {}", label, value);
		String shown = value.length() <= INSPECT_CHAT_LIMIT
				? value : value.substring(0, INSPECT_CHAT_LIMIT) + "... (full text in latest.log)";
		context.getSource().sendFeedback(Component.literal(label + ": ").withStyle(ChatFormatting.GRAY)
				.append(Component.literal(shown).withStyle(ChatFormatting.WHITE)));
	}

	private int showFilter(CommandContext<FabricClientCommandSource> context) {
		ChargeTrackerConfig config = configManager.get();
		String entries = config.filterItems.isEmpty() ? "-" : String.join(", ", config.filterItems);
		feedback(context, Component.translatable("chargetracker.command.filter." + lower(config.filterMode), entries));
		return 1;
	}

	private int addFilter(CommandContext<FabricClientCommandSource> context) {
		String item = StringArgumentType.getString(context, "item").trim();
		if (configManager.get().filterItems.stream().noneMatch(item::equalsIgnoreCase)) {
			update(context, config -> config.filterItems.add(item));
		}
		return showFilter(context);
	}

	private int removeFilter(CommandContext<FabricClientCommandSource> context) {
		String item = StringArgumentType.getString(context, "item").trim();
		if (configManager.get().filterItems.stream().noneMatch(item::equalsIgnoreCase)) {
			context.getSource().sendError(Component.translatable("chargetracker.command.filter.missing", item));
			return 0;
		}
		update(context, config -> config.filterItems.removeIf(item::equalsIgnoreCase));
		return showFilter(context);
	}

	private LiteralArgumentBuilder<FabricClientCommandSource> decimal(String name, float min, float max,
			BiConsumer<ChargeTrackerConfig, Float> setter) {
		return literal(name).then(argument("value", FloatArgumentType.floatArg(min, max)).executes(context -> {
			float value = FloatArgumentType.getFloat(context, "value");
			return change(context, name, Float.toString(value), config -> setter.accept(config, value));
		}));
	}

	private LiteralArgumentBuilder<FabricClientCommandSource> integer(String name, int min, int max,
			BiConsumer<ChargeTrackerConfig, Integer> setter) {
		return literal(name).then(argument("value", IntegerArgumentType.integer(min, max)).executes(context -> {
			int value = IntegerArgumentType.getInteger(context, "value");
			return change(context, name, Integer.toString(value), config -> setter.accept(config, value));
		}));
	}

	private LiteralArgumentBuilder<FabricClientCommandSource> flag(String name,
			BiConsumer<ChargeTrackerConfig, Boolean> setter) {
		return literal(name).then(argument("value", BoolArgumentType.bool()).executes(context -> {
			boolean value = BoolArgumentType.getBool(context, "value");
			return change(context, name, Boolean.toString(value), config -> setter.accept(config, value));
		}));
	}

	private int change(CommandContext<FabricClientCommandSource> context, String name, String value,
			Consumer<ChargeTrackerConfig> change) {
		update(context, change);
		feedback(context, Component.translatable("chargetracker.command.set", name, value));
		return 1;
	}

	private void update(CommandContext<FabricClientCommandSource> context, Consumer<ChargeTrackerConfig> change) {
		if (!configManager.update(change)) {
			context.getSource().sendError(Component.translatable("chargetracker.command.save_failed"));
		}
	}

	private static void feedback(CommandContext<FabricClientCommandSource> context, Component message) {
		MutableComponent prefix = Component.literal("[Charge Tracker] ").withStyle(ChatFormatting.LIGHT_PURPLE);
		context.getSource().sendFeedback(prefix.append(message.copy().withStyle(ChatFormatting.WHITE)));
	}

	private static String lower(Enum<?> value) {
		return value.name().toLowerCase(Locale.ROOT);
	}
}
