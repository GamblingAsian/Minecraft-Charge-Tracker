package io.github.chargetracker.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.terraformersmc.modmenu.api.ModMenuApi;
import io.github.chargetracker.ChargeTrackerClient;
import io.github.chargetracker.config.ChargeTrackerConfig;
import io.github.chargetracker.config.ChargeTrackerConfig.Mode;
import io.github.chargetracker.config.ChargeTrackerModMenu;
import io.github.chargetracker.config.ConfigManager;
import io.github.chargetracker.hud.MoveHudScreen;
import io.github.chargetracker.hud.SettingsScreen;
import io.github.chargetracker.track.TrackedItem;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.ChatScreen;

/** Runs the mod in the real client. Items are changed by the server, as on a custom server. */
public final class ChargeTrackerGameTest implements FabricClientGameTest {
	private final AtomicInteger updateRuns = new AtomicInteger();
	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		context.runOnClient(client ->
				ChargeTrackerClient.configManager().update(config -> copyDefaults(config)));
		// Stands in for a mod made later, which names this command in its fabric.mod.json.
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registries) ->
				dispatcher.register(ClientCommands.literal("updategametest").executes(command -> {
					updateRuns.incrementAndGet();
					return 1;
				})));

		TestWorldSave save;
		try (TestSingleplayerContext created = context.worldBuilder().create()) {
			world = created;
			save = created.getWorldSave();
			created.getConnection().waitForChunksRender();
			if (System.getenv("TRIAL") != null) {
				context.waitTicks(300);
				updateAll();
				context.waitTicks(300);
				context.takeScreenshot("update-all-later");
				return;
			}
			heldItem();
			inventory();
			settings();
			move();
			refillAndWarning();
			broken();
			settingsScreen();
			updateAll();
		}
		expect("cleared after disconnect", "");

		try (TestSingleplayerContext reopened = save.open()) {
			world = reopened;
			reopened.getConnection().waitForChunksRender();
			settle();
			expect("restored after reconnect", "Crystal Antler=20/25, Splashdown Staff=0/999, "
					+ "Data Wand=3/9, Plain Rod=4");
		}
	}

	private static void copyDefaults(ChargeTrackerConfig config) {
		config.resetHud();
		config.filterMode = ChargeTrackerConfig.FilterMode.ALL;
		config.filterItems.clear();
	}

	private void heldItem() {
		give("hotbar.0", "blaze_rod", "Crystal Antler", "Charges: 20 / 25");
		give("hotbar.1", "trident", "Splashdown Staff", "Charges: 899/999");
		server("item replace entity @a hotbar.2 with stick[custom_name=\"Data Wand\","
				+ "custom_data={PublicBukkitValues:{\"plugin:charges\":3,\"plugin:max_charges\":9}}]");
		server("item replace entity @a hotbar.3 with diamond_pickaxe[damage=500]");
		give("inventory.5", "breeze_rod", "Plain Rod", "Charges: 4");
		server("item replace entity @a inventory.6 with iron_sword[custom_name=\"Trap\",lore=[\"Restores 5 charges\"]]");
		settle();
		expect("held item", "Crystal Antler=20/25");
		screenshot("held");

		give("hotbar.0", "blaze_rod", "Crystal Antler", "Charges: 19 / 25");
		settle();
		expect("charge used", "Crystal Antler=19/25");
		check("change is -1", tracked().getFirst().lastChange() == -1);
		screenshot("charge-used");
		give("hotbar.0", "blaze_rod", "Crystal Antler", "Charges: 20 / 25");
		settle();
		check("change is +1", tracked().getFirst().lastChange() == 1);

		select(1);
		expect("switched item", "Splashdown Staff=899/999");
		minebounds(899, "2E");
		expect("server format", "Splashdown Staff=899");
		check("server bar level", tracked().getFirst().reading().percent() == 18);
		context.takeScreenshot("server-format");
		minebounds(0, "00");
		check("empty server bar", tracked().getFirst().reading().percent() == 0
				&& tracked().getFirst().reading().hasLevel());
		give("hotbar.1", "trident", "Splashdown Staff", "Charges: 899/999");
		select(3);
		expect("durability is not a charge", "");
		select(0);
	}

	private void inventory() {
		command("chargeinfo mode");
		expect("inventory mode", "Crystal Antler=20/25, Splashdown Staff=899/999, Data Wand=3/9, Plain Rod=4");
		give("hotbar.1", "trident", "Splashdown Staff", "Charges: 0/999");
		settle();
		expect("empty item", "Crystal Antler=20/25, Splashdown Staff=0/999, Data Wand=3/9, Plain Rod=4");
		command("chargeinfo");
		screenshot("inventory");

		command("chargeinfo set zero_charges false");
		expect("zero hidden", "Crystal Antler=20/25, Data Wand=3/9, Plain Rod=4");
		command("chargeinfo set zero_charges true");

		command("chargeinfo filter add antler");
		command("chargeinfo filter only_listed");
		expect("only listed", "Crystal Antler=20/25");
		command("chargeinfo filter except_listed");
		expect("except listed", "Splashdown Staff=0/999, Data Wand=3/9, Plain Rod=4");
		command("chargeinfo filter clear");
		command("chargeinfo filter all");

		server("item replace entity @a hotbar.2 with air");
		settle();
		expect("removed item", "Crystal Antler=20/25, Splashdown Staff=0/999, Plain Rod=4");
		server("item replace entity @a hotbar.2 with stick[custom_name=\"Data Wand\","
				+ "custom_data={PublicBukkitValues:{\"plugin:charges\":3,\"plugin:max_charges\":9}}]");
		settle();
	}

	private void settings() {
		command("chargeinfo inspect");
		command("chargeinfo set background true");
		command("chargeinfo set position bottom_right");
		command("chargeinfo set percentage true");
		command("chargeinfo set text_size 0.75");
		command("chargeinfo set opacity 0.5");
		screenshot("bottom-right");
		command("chargeinfo set position top_right");
		command("chargeinfo set scale 1.5");
		command("chargeinfo set icon false");
		command("chargeinfo set bar false");
		screenshot("top-right");
		command("chargeinfo set position bottom_left");
		screenshot("bottom-left");

		ConfigManager saved = new ConfigManager(FabricLoader.getInstance().getConfigDir().resolve("chargetracker.json"));
		saved.load();
		check("settings saved", saved.get().scale == 1.5f && !saved.get().showIcon
				&& saved.get().position == ChargeTrackerConfig.Position.BOTTOM_LEFT);

		command("chargeinfo toggle");
		check("toggled off", !ChargeTrackerClient.configManager().get().enabled);
		screenshot("disabled");
		command("chargeinfo reset");
		check("reset", ChargeTrackerClient.configManager().get().enabled
				&& ChargeTrackerClient.configManager().get().mode == Mode.HELD
				&& ChargeTrackerClient.configManager().get().scale == 1.0f);
		command("chargeinfo mode inventory");
	}

	/** Types the command in the chat and drags with the real mouse input, as a player does. */
	private void move() {
		command("chargeinfo mode held");
		select(0);
		context.getInput().pressKey(options -> options.keyChat);
		context.waitForScreen(ChatScreen.class);
		context.getInput().typeChars("/chargeinfo move");
		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitForScreen(MoveHudScreen.class);
		context.waitTicks(2);
		screenshot("move-start");

		double scale = context.computeOnClient(client -> (double) client.getWindow().getGuiScale());
		int width = context.computeOnClient(client -> client.getWindow().getGuiScaledWidth());
		int height = context.computeOnClient(client -> client.getWindow().getGuiScaledHeight());
		// Grab the panel 20 pixels inside its corner and drop that point near the bottom right.
		context.getInput().setCursorPos(24 * scale, 24 * scale);
		context.waitTick();
		context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		context.getInput().setCursorPos(width * 0.3 * scale, height * 0.3 * scale);
		context.waitTick();
		check("follows the mouse, now at " + config().position + " " + config().offsetX + "," + config().offsetY, Math.abs(config().offsetX - (width * 0.3 - 20)) <= 1
				&& Math.abs(config().offsetY - (height * 0.3 - 20)) <= 1);
		context.getInput().setCursorPos((width - 1) * scale, (height - 1) * scale);
		context.waitTick();
		screenshot("move-dragging");
		context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		check("dropped in the corner, still on screen", config().customPosition && config().offsetX == 0
				&& config().offsetY == 0 && config().position == ChargeTrackerConfig.Position.BOTTOM_RIGHT);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(null);

		ConfigManager saved = new ConfigManager(FabricLoader.getInstance().getConfigDir().resolve("chargetracker.json"));
		saved.load();
		check("dragged place saved", saved.get().customPosition
				&& saved.get().position == ChargeTrackerConfig.Position.BOTTOM_RIGHT);
		command("chargeinfo set position top_left");
		check("corner command after dragging", config().offsetX == 4 && !config().customPosition);
		command("chargeinfo mode inventory");
	}

	private void refillAndWarning() {
		command("chargeinfo mode held");
		select(1);
		minebounds(899, "2E");
		check("no refill items yet", tracked().getFirst().refillItems() == 0);
		server("item replace entity @a hotbar.5 with glowstone_dust[custom_name=\"\uA8F4 Mystic Ash\"] 12");
		server("item replace entity @a inventory.9 with glowstone_dust[custom_name=\"Trainer's Ash\"] 5");
		settle();
		check("counts only the right ash", tracked().getFirst().refillItems() == 12);

		// Nine uses, 1.5 seconds apart, one charge each.
		int charges = 500;
		for (int i = 0; i < 9; i++) {
			minebounds(--charges, "1A");
			context.waitTicks(27);
		}
		long seconds = tracked().getFirst().secondsLeft();
		check("time left is plausible: " + seconds, seconds > 491 && seconds < 1100);
		AtomicInteger sounds = new AtomicInteger();
		context.runOnClient(client -> ChargeTrackerClient.tracker().setWarningListener(empty -> sounds.incrementAndGet()));
		check("no flashing above the limit", !tracked().getFirst().low());
		screenshot("details");

		minebounds(--charges, "19");
		check("warns when crossing 10%", tracked().getFirst().low() && sounds.get() == 1);
		minebounds(--charges, "12");
		context.waitTicks(120);
		check("still flashing long after, with one sound", tracked().getFirst().low() && sounds.get() == 1);
		context.waitFor(client -> ChargeTrackerClient.tracker().ticks() % 12 == 1);
		screenshot("warning");
		context.waitFor(client -> ChargeTrackerClient.tracker().ticks() % 12 == 7);
		screenshot("warning-off");
		minebounds(charges + 50, "1D");
		check("refill ends the flashing", !tracked().getFirst().low());
		minebounds(0, "00");
		check("warns when empty", tracked().getFirst().low() && sounds.get() == 2);
		command("chargeinfo set low_warning false");
		check("flashing can be turned off", !tracked().getFirst().low());
		command("chargeinfo set low_warning true");

		server("item replace entity @a hotbar.5 with air");
		server("item replace entity @a inventory.9 with air");
		give("hotbar.1", "trident", "Splashdown Staff", "Charges: 0/999");
		select(0);
	}

	/** The lines of a broken Minebounds flask, and of a broken sword that has no charges. */
	private void broken() {
		String lines = "\"∞ ᴅᴜʀᴀʙɪʟɪᴛʏ\",\"692 ᴄʜᴀʀɢᴇꜱ\",\"\uA8F4 ᴅᴇᴀᴛʜʙᴏᴜɴᴅ\"";
		String line = ",\"\uE123 ʙʀᴏᴋᴇɴ (25,000 ɢᴇᴍꜱ ᴛᴏ ʀᴇᴘᴀɪʀ)\"";
		String flask = "item replace entity @a hotbar.6 with paper[custom_name=\"Cursed Flask\",lore=[" + lines;
		String sword = "item replace entity @a hotbar.7 with iron_sword[custom_name=\"Bound Sword\",lore=[\"\"";
		AtomicInteger sounds = new AtomicInteger();
		context.runOnClient(client -> ChargeTrackerClient.tracker().setWarningListener(empty -> sounds.incrementAndGet()));

		select(6);
		server(flask + "]]");
		settle();
		expect("working flask", "Cursed Flask=692");
		check("no warning for a working item", !tracked().getFirst().low() && sounds.get() == 0);
		// As on death: the inventory is emptied before the broken item is handed out.
		server("item replace entity @a hotbar.6 with air");
		settle();
		server(flask + line + "]]");
		settle();
		expect("broken flask", "Cursed Flask=692 broken");
		check("repair price", tracked().getFirst().broken().repairCost().equals("25,000 gems"));
		check("broken item flashes, one sound", tracked().getFirst().low() && sounds.get() == 1);
		context.waitFor(client -> ChargeTrackerClient.tracker().ticks() % 12 == 1);
		screenshot("broken");
		context.waitFor(client -> ChargeTrackerClient.tracker().ticks() % 12 == 7);
		screenshot("broken-off");
		select(0);
		select(6);
		check("no second sound for the same break", sounds.get() == 1);

		server(sword + line + "]]");
		select(7);
		settle();
		expect("broken sword without charges", "Bound Sword=broken");
		check("sound for the sword", tracked().getFirst().low() && sounds.get() == 2);
		command("chargeinfo");
		command("chargeinfo inspect");
		command("chargeinfo set low_warning false");
		check("still listed without warnings", tracked().size() == 1 && !tracked().getFirst().low());
		command("chargeinfo set low_warning true");
		server(sword + "]]");
		settle();
		expect("repaired sword", "");
		server(sword + line + "]]");
		settle();
		check("sounds again when it breaks again", sounds.get() == 3);

		command("chargeinfo mode inventory");
		context.waitFor(client -> ChargeTrackerClient.tracker().ticks() % 12 == 1);
		screenshot("broken-inventory");
		command("chargeinfo mode held");
		server("item replace entity @a hotbar.6 with air");
		server("item replace entity @a hotbar.7 with air");
		select(0);
	}

	private void settingsScreen() {
		command("chargeinfo settings");
		context.waitForScreen(SettingsScreen.class);
		screenshot("settings");
		context.getInput().setCursorPos(427, 300);
		context.getInput().scroll(-20);
		context.waitTicks(2);
		screenshot("settings-bottom");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(null);

		command("chargeinfo settings");
		context.waitForScreen(SettingsScreen.class);
		// Positions as in the "settings" screenshot. The buttons are in a scrolling list, which clickScreenButton skips.
		click(586, 365);
		check("button changes a setting", !config().showZeroCharges);
		click(586, 365);
		check("button changes it back", config().showZeroCharges);
		click(700, 265);
		float scale = config().scale;
		check("slider changes the size: " + scale, scale > 1.5f);
		screenshot("settings-slider");
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(null);
		check("slider value saved", savedScale() == scale);
		command("chargeinfo set scale 1.0");

		command("chargeinfo settings");
		context.waitForScreen(SettingsScreen.class);
		click(265, 93);
		context.waitForScreen(MoveHudScreen.class);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitForScreen(null);

		context.setScreen(() -> FabricLoader.getInstance().getEntrypoints("modmenu", ModMenuApi.class).stream()
				.filter(ChargeTrackerModMenu.class::isInstance).findFirst().orElseThrow()
				.getModConfigScreenFactory().create(null));
		context.waitForScreen(SettingsScreen.class);
		context.setScreen(() -> null);
		check("settings survive opening the screens", config().scale == 1.0f && config().warnPercent == 10);
		command("chargeinfo mode inventory");
	}

	private void updateAll() {
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		command("updateallmods");
		check("update all reaches a mod it was not written for", updateRuns.get() == 1);
		context.takeScreenshot("update-all");
	}

	private static float savedScale() {
		ConfigManager saved = new ConfigManager(FabricLoader.getInstance().getConfigDir().resolve("chargetracker.json"));
		saved.load();
		return saved.get().scale;
	}

	private void click(double x, double y) {
		context.getInput().setCursorPos(x, y);
		context.waitTick();
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	private static ChargeTrackerConfig config() {
		return ChargeTrackerClient.configManager().get();
	}

	/** The exact component layout that the Minebounds server sends. */
	private void minebounds(int charges, String level) {
		String shift = "font:\"nexo:shift\"";
		server("item replace entity @a hotbar.1 with paper[custom_name=[{text:\"\uA8F4\"},{text:\"Splashdown Staff\","
				+ "color:\"#55AAFF\",font:\"minebounds:item_name\"}],lore=[\"Use 1 Mystic Ash to Gain 50 Charges\","
				+ "{text:\"\",italic:false,extra:[{text:\"" + charges + "\",color:\"#BBFFFF\"},{text:\"\uE114\"," + shift
				+ "},{text:\"ᴄʜᴀʀɢᴇꜱ\",color:\"aqua\"},{text:\"\uE116\uE115\uE113\"," + shift
				+ "},{text:\"\uA96C\",color:\"#" + level + "86A5\",font:\"minecraft:default\"},{text:\"\uE101\"," + shift
				+ "}]}]]");
		settle();
	}

	private void give(String slot, String item, String name, String lore) {
		server("item replace entity @a " + slot + " with " + item + "[custom_name={text:\"" + name
				+ "\",color:\"aqua\",italic:false},lore=[\"Right click to use\",{text:\"" + lore + "\",color:\"gray\"}]]");
	}

	private void server(String command) {
		world.getServer().runCommand(command);
	}

	private void command(String command) {
		context.runOnClient(client -> client.player.connection.sendCommand(command));
		context.waitTicks(2);
	}

	private void screenshot(String name) {
		context.runOnClient(client -> {
			client.gui.hud.getChat().clearMessages(false);
			client.gui.toastManager().clear();
		});
		context.takeScreenshot(name);
	}

	private void select(int slot) {
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(slot));
		context.waitTicks(2);
	}

	private void settle() {
		world.getConnection().waitForClientboundPackets();
		context.waitTicks(3);
	}

	private List<TrackedItem> tracked() {
		return context.computeOnClient(client -> ChargeTrackerClient.tracker().items());
	}

	private void expect(String what, String expected) {
		String actual = tracked().stream()
				.map(item -> item.name().getString() + "=" + (!item.hasCharges() ? "broken"
						: item.reading().current() + (item.reading().hasMax() ? "/" + item.reading().max() : "")
								+ (item.broken() != null ? " broken" : "")))
				.collect(Collectors.joining(", "));
		if (!actual.equals(expected)) {
			throw new AssertionError(what + ": expected <" + expected + "> but was <" + actual + ">");
		}
		ChargeTrackerClient.LOGGER.info("[test] {} OK: {}", what, actual);
	}

	private static void check(String what, boolean condition) {
		if (!condition) {
			throw new AssertionError(what);
		}
		ChargeTrackerClient.LOGGER.info("[test] {} OK", what);
	}
}
