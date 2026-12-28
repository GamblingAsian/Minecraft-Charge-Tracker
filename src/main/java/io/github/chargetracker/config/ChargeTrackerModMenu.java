package io.github.chargetracker.config;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import io.github.chargetracker.ChargeTrackerClient;

/** Adds the settings button in Mod Menu. Only loaded when Mod Menu is installed. */
public final class ChargeTrackerModMenu implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return ChargeTrackerClient::settingsScreen;
	}
}
