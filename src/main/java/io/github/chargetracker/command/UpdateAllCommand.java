package io.github.chargetracker.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.chargetracker.ChargeTrackerClient;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/**
 * The client-side {@code /updateallmods} command. It runs the update command of every installed GamblingAsian mod,
 * so each mod still downloads, checks and installs its own release, and answers in chat itself.
 */
public final class UpdateAllCommand {
	/**
	 * A mod joins in by naming its update command, without the slash, in its fabric.mod.json:
	 * {@code "custom": {"gamblingasian:update_command": "updatemymod"}}.
	 */
	private static final String METADATA_KEY = "gamblingasian:update_command";

	/** Mods released before the metadata key existed. New mods do not belong here. */
	private static final Map<String, String> OLDER_MODS = Map.of(
			ChargeTrackerClient.MOD_ID, "chargeinfo update",
			"miningxphud", "updatexphud",
			"progresshud", "updatetreasure",
			"elderminetimer", "updateeldertimer",
			"mineboundsdrops", "mbdrops update",
			"echowaypoint", "updateechowaypoint",
			"mineboundsmap", "updateworldmap",
			"chestsearch", "updatechestsearch");

	private UpdateAllCommand() {
	}

	public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(ClientCommands.literal("updateallmods")
				.executes(context -> updateAll(dispatcher, context.getSource())));
	}

	private static int updateAll(CommandDispatcher<FabricClientCommandSource> dispatcher,
			FabricClientCommandSource source) {
		Map<String, String> commands = installedMods();
		feedback(source, Component.translatable("chargetracker.update_all.checking", commands.size(),
				String.join(", ", commands.keySet())));
		int started = 0;
		for (Map.Entry<String, String> mod : commands.entrySet()) {
			try {
				dispatcher.execute(mod.getValue(), source);
				started++;
			} catch (CommandSyntaxException | RuntimeException e) {
				// One broken mod must not stop the others from updating.
				ChargeTrackerClient.LOGGER.warn("Could not run /{} for {}", mod.getValue(), mod.getKey(), e);
				source.sendError(Component.translatable("chargetracker.update_all.failed", mod.getKey()));
			}
		}
		return started;
	}

	/** The update command of each installed mod, by the mod's name. */
	private static Map<String, String> installedMods() {
		Map<String, String> commands = new TreeMap<>();
		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			CustomValue declared = mod.getMetadata().getCustomValue(METADATA_KEY);
			String command = declared != null && declared.getType() == CustomValue.CvType.STRING
					? declared.getAsString() : OLDER_MODS.get(mod.getMetadata().getId());
			if (command != null) {
				commands.put(mod.getMetadata().getName(), command);
			}
		}
		return commands;
	}

	private static void feedback(FabricClientCommandSource source, Component message) {
		source.sendFeedback(Component.literal("[Update All] ").withStyle(ChatFormatting.LIGHT_PURPLE)
				.append(message.copy().withStyle(ChatFormatting.WHITE)));
	}
}
