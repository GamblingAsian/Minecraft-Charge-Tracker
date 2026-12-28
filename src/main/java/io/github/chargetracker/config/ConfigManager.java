package io.github.chargetracker.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import io.github.chargetracker.ChargeTrackerClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Loads, saves and announces changes to the settings. */
public final class ConfigManager {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private final Path file;
	private final List<Runnable> listeners = new ArrayList<>();
	private ChargeTrackerConfig config = new ChargeTrackerConfig();
	private List<Pattern> compiledPatterns = List.of();
	private int revision;

	public ConfigManager(Path file) {
		this.file = file;
	}

	public ChargeTrackerConfig get() {
		return config;
	}

	/** Goes up on every change, so that derived objects know when to rebuild. */
	public int revision() {
		return revision;
	}

	public List<Pattern> compiledPatterns() {
		return compiledPatterns;
	}

	public void addListener(Runnable listener) {
		listeners.add(listener);
	}

	/** Reads the file. Returns false when it was unreadable and defaults are used instead. */
	public boolean load() {
		boolean valid = true;
		ChargeTrackerConfig loaded = null;
		if (Files.exists(file)) {
			try {
				loaded = GSON.fromJson(Files.readString(file), ChargeTrackerConfig.class);
			} catch (IOException | JsonParseException e) {
				valid = false;
				ChargeTrackerClient.LOGGER.error("Could not read {}, using default settings", file, e);
				keepBrokenFile();
			}
		}
		config = loaded == null ? new ChargeTrackerConfig() : loaded;
		apply();
		return valid;
	}

	/** Changes settings, then saves them. Returns false when saving failed; the change still applies. */
	public boolean update(Consumer<ChargeTrackerConfig> change) {
		change.accept(config);
		apply();
		return save();
	}

	private void apply() {
		config.sanitize();
		compiledPatterns = compile(config.customPatterns);
		revision++;
		listeners.forEach(Runnable::run);
	}

	private boolean save() {
		Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
		try {
			Files.createDirectories(file.getParent());
			// Written to a second file first, so a crash cannot leave a half-written config.
			Files.writeString(temporary, GSON.toJson(config));
			Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
			return true;
		} catch (IOException e) {
			ChargeTrackerClient.LOGGER.error("Could not save {}", file, e);
			return false;
		}
	}

	private void keepBrokenFile() {
		try {
			Files.copy(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			ChargeTrackerClient.LOGGER.warn("Could not back up the unreadable config", e);
		}
	}

	private static List<Pattern> compile(List<String> sources) {
		List<Pattern> patterns = new ArrayList<>();
		for (String source : sources) {
			try {
				Pattern pattern = Pattern.compile(source, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
				if (pattern.namedGroups().containsKey("current")) {
					patterns.add(pattern);
				} else {
					ChargeTrackerClient.LOGGER.warn("Ignoring custom pattern without a (?<current>...) group: {}", source);
				}
			} catch (PatternSyntaxException e) {
				ChargeTrackerClient.LOGGER.warn("Ignoring invalid custom pattern: {}", source, e);
			}
		}
		return List.copyOf(patterns);
	}
}
