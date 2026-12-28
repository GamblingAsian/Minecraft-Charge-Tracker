package io.github.chargetracker.update;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.fabricmc.loader.api.Version;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs the updater against a small local web server. */
class ReleaseInstallerTest {
	@TempDir
	Path mods;
	private HttpServer server;
	private String base;
	private byte[] jar;
	private String json;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/", exchange -> {
			byte[] body = exchange.getRequestURI().getPath().equals("/latest")
					? json.getBytes(StandardCharsets.UTF_8) : jar;
			exchange.sendResponseHeaders(200, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
		base = "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort();
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private ReleaseInstaller installer(String current) throws Exception {
		Map<String, Version> installed = Map.of("minecraft", Version.parse("26.4.1"));
		return new ReleaseInstaller(URI.create(base + "/latest"), base + "/download/", "chargetracker",
				Version.parse(current), id -> Optional.ofNullable(installed.get(id)));
	}

	private static byte[] modJar(String id, String version, String minecraft) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
			zip.putNextEntry(new ZipEntry("fabric.mod.json"));
			zip.write("{\"id\":\"%s\",\"version\":\"%s\",\"depends\":{\"minecraft\":\"%s\"}}"
					.formatted(id, version, minecraft).getBytes(StandardCharsets.UTF_8));
		}
		return bytes.toByteArray();
	}

	private void publish(String version, byte[] content, String url) throws Exception {
		jar = content;
		String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
		json = "{\"tag_name\":\"v%1$s\",\"assets\":[{\"name\":\"charge-tracker-%1$s-sources.jar\"},"
				.formatted(version) + "{\"name\":\"charge-tracker-%s.jar\",\"browser_download_url\":\"%s\",\"digest\":\"sha256:%s\"}]}"
				.formatted(version, url, hash);
	}

	private void assertRejected() throws Exception {
		ReleaseInstaller installer = installer("1.0.0");
		assertThrows(IOException.class, () -> installer.install(installer.findUpdate().orElseThrow(), mods));
		try (Stream<Path> files = Files.list(mods)) {
			assertEquals(0, files.count(), "nothing may be left in the mods folder");
		}
	}

	@Test
	void installsNewerVersion() throws Exception {
		publish("1.10.0", modJar("chargetracker", "1.10.0", "26.4.1"), base + "/download/x.jar");
		ReleaseInstaller installer = installer("1.9.0");
		Path installed = installer.install(installer.findUpdate().orElseThrow(), mods);
		assertEquals("charge-tracker-1.10.0.jar", installed.getFileName().toString());
		assertArrayEquals(jar, Files.readAllBytes(installed));
	}

	@Test
	void ignoresSameAndOlderVersions() throws Exception {
		publish("1.2.0", modJar("chargetracker", "1.2.0", "26.4.1"), base + "/download/x.jar");
		assertTrue(installer("1.2.0").findUpdate().isEmpty());
		assertTrue(installer("1.10.0").findUpdate().isEmpty());
	}

	@Test
	void rejectsWrongChecksum() throws Exception {
		publish("2.0.0", modJar("chargetracker", "2.0.0", "26.4.1"), base + "/download/x.jar");
		jar = modJar("chargetracker", "2.0.0", "26.4.2");
		assertRejected();
	}

	@Test
	void rejectsOtherMinecraftVersionAndOtherMods() throws Exception {
		publish("2.0.0", modJar("chargetracker", "2.0.0", "27.1"), base + "/download/x.jar");
		assertRejected();
		publish("2.0.0", modJar("something", "2.0.0", "26.4.1"), base + "/download/x.jar");
		assertRejected();
	}

	@Test
	void rejectsDownloadsOutsideTheRepository() throws Exception {
		publish("2.0.0", modJar("chargetracker", "2.0.0", "26.4.1"), base + "/elsewhere/x.jar");
		assertThrows(IOException.class, () -> installer("1.0.0").findUpdate());
	}

	@Test
	void removesOnlyOlderCopiesOfThisMod() throws Exception {
		Path running = Files.write(mods.resolve("charge-tracker-1.1.0.jar"), modJar("chargetracker", "1.1.0", "*"));
		Path old = Files.write(mods.resolve("charge-tracker-1.0.0.jar"), modJar("chargetracker", "1.0.0", "*"));
		Path newer = Files.write(mods.resolve("charge-tracker-1.2.0.jar"), modJar("chargetracker", "1.2.0", "*"));
		Path otherMod = Files.write(mods.resolve("charge-tracker-addon.jar"), modJar("addon", "0.1.0", "*"));
		Path broken = Files.writeString(mods.resolve("charge-tracker-broken.jar"), "not a jar");
		assertEquals(1, installer("1.1.0").removeOldVersions(running));
		assertFalse(Files.exists(old));
		for (Path kept : new Path[] {running, newer, otherMod, broken}) {
			assertTrue(Files.exists(kept), kept.toString());
		}
	}
}
