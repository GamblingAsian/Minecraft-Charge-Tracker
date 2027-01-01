package io.github.chargetracker;

import io.github.chargetracker.command.ChargeInfoCommand;
import io.github.chargetracker.command.UpdateAllCommand;
import io.github.chargetracker.config.ConfigManager;
import io.github.chargetracker.detect.ChargeDetector;
import io.github.chargetracker.hud.ChargeHudRenderer;
import io.github.chargetracker.hud.MoveHudScreen;
import io.github.chargetracker.hud.SettingsScreen;
import io.github.chargetracker.track.ItemTrackingManager;
import io.github.chargetracker.update.UpdateManager;
import java.util.function.Supplier;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Entry point: creates the components and connects them to Fabric's client events. */
public final class ChargeTrackerClient implements ClientModInitializer {
	public static final String MOD_ID = "chargetracker";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static ItemTrackingManager tracker;
	private static ConfigManager configManager;
	private static ChargeHudRenderer renderer;
	private Supplier<Screen> nextScreen;

	@Override
	public void onInitializeClient() {
		configManager = new ConfigManager(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".json"));
		configManager.load();

		tracker = new ItemTrackingManager(configManager, new ChargeDetector(configManager));
		// Anything that changes the config, commands included, makes the tracker re-read every item.
		configManager.addListener(tracker::invalidate);
		tracker.setWarningListener(ChargeTrackerClient::playWarning);

		UpdateManager updates = new UpdateManager(configManager);

		renderer = new ChargeHudRenderer(configManager, tracker);

		ClientTickEvents.END_CLIENT_TICK.register(tracker::tick);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			// The chat closes itself after running a command, so the screen has to open a moment later.
			if (nextScreen != null && client.player != null) {
				client.gui.setScreen(nextScreen.get());
			}
			nextScreen = null;
		});
		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> client.execute(() -> {
			tracker.clear();
			updates.onJoin(client);
		}));
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> client.execute(tracker::clear));

		// Drawn below the chat, so chat messages are never hidden by the panel.
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath(MOD_ID, "charge_hud"), renderer);

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
			new ChargeInfoCommand(configManager, tracker, updates, () -> nextScreen = ChargeTrackerClient::moveScreen,
					() -> nextScreen = () -> settingsScreen(null)).register(dispatcher);
			// The command moved to the MineBounds Mod Menu. Without that mod, this one still has it.
			if (!FabricLoader.getInstance().isModLoaded("mineboundsmenu")) {
				UpdateAllCommand.register(dispatcher);
			}
		});

		updates.start();
	}

	private static void playWarning(boolean empty) {
		if (configManager.get().warningSound) {
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
					empty ? SoundEvents.NOTE_BLOCK_BASS : SoundEvents.NOTE_BLOCK_PLING, empty ? 0.6f : 0.9f, 1.0f));
		}
	}

	private static Screen moveScreen() {
		return new MoveHudScreen(configManager, tracker, renderer);
	}

	public static Screen settingsScreen(Screen parent) {
		return new SettingsScreen(parent, configManager, ChargeTrackerClient::moveScreen);
	}

	public static ItemTrackingManager tracker() {
		return tracker;
	}

	public static ChargeHudRenderer renderer() {
		return renderer;
	}

	public static ConfigManager configManager() {
		return configManager;
	}
}
