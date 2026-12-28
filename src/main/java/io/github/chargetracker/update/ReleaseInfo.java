package io.github.chargetracker.update;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.net.URI;
import java.util.Locale;

/** The parts of a GitHub release that the updater needs. */
record ReleaseInfo(String version, String fileName, URI download, String sha256) {
	/**
	 * Reads GitHub's answer for a repository's latest release.
	 *
	 * @throws JsonParseException when the mod JAR, its checksum or a download address inside the repository is missing
	 */
	static ReleaseInfo parse(String json, String downloadPrefix) {
		try {
			JsonObject release = JsonParser.parseString(json).getAsJsonObject();
			String tag = release.get("tag_name").getAsString();
			String version = tag.startsWith("v") ? tag.substring(1) : tag;
			if (!version.matches("[0-9A-Za-z.+-]{1,64}")) {
				throw new JsonParseException("Unexpected release tag");
			}
			String fileName = "charge-tracker-" + version + ".jar";
			for (JsonElement element : release.getAsJsonArray("assets")) {
				JsonObject asset = element.getAsJsonObject();
				if (!asset.get("name").getAsString().equals(fileName)) {
					continue;
				}
				String url = asset.get("browser_download_url").getAsString();
				String digest = asset.get("digest").getAsString().toLowerCase(Locale.ROOT);
				if (!url.startsWith(downloadPrefix) || !digest.matches("sha256:[0-9a-f]{64}")) {
					throw new JsonParseException("Unexpected download address or checksum");
				}
				return new ReleaseInfo(version, fileName, URI.create(url), digest.substring("sha256:".length()));
			}
			throw new JsonParseException("The release has no " + fileName);
		} catch (IllegalStateException | NullPointerException | ClassCastException | UnsupportedOperationException
				| IllegalArgumentException e) {
			throw new JsonParseException("Unexpected release data", e);
		}
	}
}
