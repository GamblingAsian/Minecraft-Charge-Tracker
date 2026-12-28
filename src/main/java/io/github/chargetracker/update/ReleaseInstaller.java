package io.github.chargetracker.update;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;

/**
 * Finds, checks and stores new versions of this mod.
 *
 * <p>A running JAR cannot be replaced on Windows, so the new version is stored next to it. Fabric
 * Loader starts the newest version on the next launch, and that version then removes the old file.
 */
final class ReleaseInstaller {
	private static final int MAX_JAR_BYTES = 10 * 1024 * 1024;
	private static final int MAX_JSON_BYTES = 1024 * 1024;

	private final HttpClient http = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(10))
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();
	private final URI latestRelease;
	private final String downloadPrefix;
	private final String modId;
	private final Version currentVersion;
	private final Function<String, Optional<Version>> installedVersions;

	ReleaseInstaller(URI latestRelease, String downloadPrefix, String modId, Version currentVersion,
			Function<String, Optional<Version>> installedVersions) {
		this.latestRelease = latestRelease;
		this.downloadPrefix = downloadPrefix;
		this.modId = modId;
		this.currentVersion = currentVersion;
		this.installedVersions = installedVersions;
	}

	/** The latest release, or empty when this version is already up to date. */
	Optional<ReleaseInfo> findUpdate() throws IOException, InterruptedException {
		byte[] json = get(latestRelease, MAX_JSON_BYTES);
		try {
			ReleaseInfo release = ReleaseInfo.parse(new String(json, StandardCharsets.UTF_8), downloadPrefix);
			return Version.parse(release.version()).compareTo(currentVersion) > 0 ? Optional.of(release) : Optional.empty();
		} catch (JsonParseException | VersionParsingException e) {
			throw new IOException("Unusable release information", e);
		}
	}

	/** Downloads a release and stores it in the mods folder, but only if every check passes. */
	Path install(ReleaseInfo release, Path modsFolder) throws IOException, InterruptedException {
		Path target = modsFolder.resolve(release.fileName());
		if (Files.exists(target)) {
			return target;
		}
		byte[] jar = get(release.download(), MAX_JAR_BYTES);
		if (!sha256(jar).equals(release.sha256())) {
			throw new IOException("The download does not match its checksum");
		}
		// Fabric Loader only looks at .jar files, so an unfinished or rejected file is never started.
		Path temporary = modsFolder.resolve(release.fileName() + ".part");
		try {
			Files.write(temporary, jar);
			checkCompatible(readMetadata(temporary), release.version());
			Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			Files.deleteIfExists(temporary);
		}
		return target;
	}

	/** Deletes older copies of this mod from its folder. Returns how many were removed. */
	int removeOldVersions(Path runningJar) throws IOException {
		int removed = 0;
		try (DirectoryStream<Path> files = Files.newDirectoryStream(runningJar.getParent(), "charge-tracker-*.jar")) {
			for (Path file : files) {
				if (!Files.isSameFile(file, runningJar) && isOlderVersion(file)) {
					Files.delete(file);
					removed++;
				}
			}
		}
		return removed;
	}

	private boolean isOlderVersion(Path jar) {
		try {
			JsonObject metadata = readMetadata(jar);
			return metadata.get("id").getAsString().equals(modId)
					&& Version.parse(metadata.get("version").getAsString()).compareTo(currentVersion) < 0;
		} catch (IOException | RuntimeException | VersionParsingException e) {
			return false;
		}
	}

	private void checkCompatible(JsonObject metadata, String version) throws IOException {
		try {
			if (!metadata.get("id").getAsString().equals(modId)
					|| !metadata.get("version").getAsString().equals(version)) {
				throw new IOException("The download is not the expected mod version");
			}
			for (Map.Entry<String, JsonElement> dependency : metadata.getAsJsonObject("depends").entrySet()) {
				String required = dependency.getValue().getAsString();
				Optional<Version> installed = installedVersions.apply(dependency.getKey());
				if (installed.isEmpty() || !VersionPredicate.parse(required).test(installed.get())) {
					throw new IOException("Version " + version + " needs " + dependency.getKey() + " " + required);
				}
			}
		} catch (RuntimeException | VersionParsingException e) {
			throw new IOException("The download has unusable mod information", e);
		}
	}

	private static JsonObject readMetadata(Path jar) throws IOException {
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			ZipEntry entry = zip.getEntry("fabric.mod.json");
			if (entry == null) {
				throw new IOException("Not a Fabric mod: " + jar.getFileName());
			}
			try (InputStream stream = zip.getInputStream(entry)) {
				String json = new String(stream.readNBytes(MAX_JSON_BYTES), StandardCharsets.UTF_8);
				return JsonParser.parseString(json).getAsJsonObject();
			} catch (JsonParseException | IllegalStateException e) {
				throw new IOException("Unreadable mod information in " + jar.getFileName(), e);
			}
		}
	}

	private byte[] get(URI uri, int maxBytes) throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder(uri)
				.timeout(Duration.ofSeconds(30))
				.header("User-Agent", "Minecraft-Charge-Tracker")
				.build();
		HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
		try (InputStream body = response.body()) {
			if (response.statusCode() != 200) {
				throw new IOException("Unexpected answer " + response.statusCode() + " from " + uri.getHost());
			}
			byte[] data = body.readNBytes(maxBytes + 1);
			if (data.length > maxBytes) {
				throw new IOException("Answer from " + uri.getHost() + " is too large");
			}
			return data;
		}
	}

	private static String sha256(byte[] data) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("Every Java version provides SHA-256", e);
		}
	}
}
