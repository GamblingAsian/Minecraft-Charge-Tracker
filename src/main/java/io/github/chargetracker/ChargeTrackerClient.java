package io.github.chargetracker;

import io.github.chargetracker.command.ChargeInfoCommand;
import io.github.chargetracker.config.ConfigManager;
import io.github.chargetracker.detect.ChargeDetector;
import io.github.chargetracker.hud.ChargeHudRenderer;
import io.github.chargetracker.track.ItemTrackingManager;
import io.github.chargetracker.update.UpdateManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Entry point: creates the components and connects them to Fabric's client events. */
public final class ChargeTrackerClient implements ClientModInitializer {
	public static final String MOD_ID = "chargetracker";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static ItemTrackingManager tracker;
	private static ConfigManager configManager;

	@Override
	public void onInitializeClient() {
		configManager = new ConfigManager(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".json"));
		configManager.load();

		tracker = new ItemTrackingManager(configManager, new ChargeDetector(configManager));
		// Anything that changes the config, commands included, makes the tracker re-read every item.
		configManager.addListener(tracker::invalidate);

		UpdateManager updates = new UpdateManager(configManager);

		ClientTickEvents.END_CLIENT_TICK.register(tracker::tick);
		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> client.execute(() -> {
			tracker.clear();
			updates.onJoin(client);
		}));
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> client.execute(tracker::clear));

		// Drawn below the chat, so chat messages are never hidden by the panel.
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath(MOD_ID, "charge_hud"), new ChargeHudRenderer(configManager, tracker));

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) ->
				new ChargeInfoCommand(configManager, tracker, updates).register(dispatcher));

		updates.start();
	}

	public static ItemTrackingManager tracker() {
		return tracker;
	}

	public static ConfigManager configManager() {
		return configManager;
	}
}
