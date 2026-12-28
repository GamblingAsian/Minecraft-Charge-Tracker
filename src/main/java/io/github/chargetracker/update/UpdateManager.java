package io.github.chargetracker.update;

import io.github.chargetracker.ChargeTrackerClient;
import io.github.chargetracker.config.ChargeTrackerConfig.AutoUpdate;
import io.github.chargetracker.config.ConfigManager;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Keeps the mod up to date from its GitHub releases, in the background. */
public final class UpdateManager {
	private static final String REPOSITORY = "GamblingAsian/Minecraft-Charge-Tracker";

	private final ConfigManager configManager;
	private final ReleaseInstaller installer;
	private final AtomicBoolean busy = new AtomicBoolean();
	private Component pendingMessage;

	public UpdateManager(ConfigManager configManager) {
		this.configManager = configManager;
		FabricLoader loader = FabricLoader.getInstance();
		installer = new ReleaseInstaller(
				URI.create("https://api.github.com/repos/" + REPOSITORY + "/releases/latest"),
				"https://github.com/" + REPOSITORY + "/releases/download/",
				ChargeTrackerClient.MOD_ID,
				mod().getMetadata().getVersion(),
				id -> loader.getModContainer(id).map(container -> container.getMetadata().getVersion()));
	}

	/** Cleans up after an earlier update and looks for a new one, as far as the settings allow. */
	public void start() {
		Optional<Path> jar = runningJar();
		AutoUpdate setting = configManager.get().autoUpdate;
		if (jar.isEmpty()) {
			return;
		}
		run(() -> {
			try {
				int removed = installer.removeOldVersions(jar.get());
				if (removed > 0) {
					ChargeTrackerClient.LOGGER.info("Removed {} older version(s) of this mod", removed);
				}
			} catch (IOException e) {
				ChargeTrackerClient.LOGGER.warn("Could not remove an older version of this mod", e);
			}
			if (setting != AutoUpdate.OFF) {
				check(jar.get(), setting == AutoUpdate.INSTALL, false, this::showWhenInGame);
			}
		});
	}

	/** Looks for an update now and installs it, whatever the setting is. Always answers through {@code reply}. */
	public void updateNow(Consumer<Component> reply) {
		Consumer<Component> onClient = message -> Minecraft.getInstance().execute(() -> reply.accept(message));
		Optional<Path> jar = runningJar();
		if (jar.isEmpty()) {
			reply.accept(Component.translatable("chargetracker.update.unsupported"));
		} else if (!run(() -> check(jar.get(), true, true, onClient))) {
			reply.accept(Component.translatable("chargetracker.update.busy"));
		}
	}

	/** Shows a message that arrived before the player was in a world. */
	public void onJoin(Minecraft client) {
		if (pendingMessage != null && client.player != null) {
			client.player.sendSystemMessage(pendingMessage);
			pendingMessage = null;
		}
	}

	private void check(Path jar, boolean install, boolean manual, Consumer<Component> reply) {
		try {
			Optional<ReleaseInfo> update = installer.findUpdate();
			if (update.isEmpty()) {
				ChargeTrackerClient.LOGGER.info("This is the latest version");
				if (manual) {
					reply.accept(Component.translatable("chargetracker.update.latest"));
				}
			} else if (install) {
				Path installed = installer.install(update.get(), jar.getParent());
				ChargeTrackerClient.LOGGER.info("Installed {}, active after a restart", installed.getFileName());
				reply.accept(Component.translatable("chargetracker.update.installed", update.get().version()));
			} else {
				reply.accept(Component.translatable("chargetracker.update.available", update.get().version()));
			}
		} catch (IOException e) {
			// Being offline is normal, so an automatic check only leaves a line in the log.
			ChargeTrackerClient.LOGGER.warn("Update check failed: {}", e.toString());
			if (manual) {
				reply.accept(Component.translatable("chargetracker.update.failed"));
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private boolean run(Runnable task) {
		if (!busy.compareAndSet(false, true)) {
			return false;
		}
		Thread.ofVirtual().name("chargetracker-update").start(() -> {
			try {
				task.run();
			} finally {
				busy.set(false);
			}
		});
		return true;
	}

	private void showWhenInGame(Component message) {
		Minecraft client = Minecraft.getInstance();
		client.execute(() -> {
			pendingMessage = Component.literal("[Charge Tracker] ").append(message);
			onJoin(client);
		});
	}

	/** Empty in a development environment, where the mod is not a JAR in a mods folder. */
	private static Optional<Path> runningJar() {
		ModOrigin origin = mod().getOrigin();
		if (FabricLoader.getInstance().isDevelopmentEnvironment() || origin.getKind() != ModOrigin.Kind.PATH) {
			return Optional.empty();
		}
		List<Path> paths = origin.getPaths();
		return paths.size() == 1 && Files.isRegularFile(paths.getFirst())
				? Optional.of(paths.getFirst().toAbsolutePath()) : Optional.empty();
	}

	private static ModContainer mod() {
		return FabricLoader.getInstance().getModContainer(ChargeTrackerClient.MOD_ID).orElseThrow();
	}
}
