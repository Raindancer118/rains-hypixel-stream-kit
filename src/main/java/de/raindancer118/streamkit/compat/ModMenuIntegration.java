package de.raindancer118.streamkit.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.mc.SettingsScreen;

/** Mod Menu's settings button. Only loaded when Mod Menu is installed and asks for this entrypoint. */
public final class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return parent -> new SettingsScreen(StreamKit.get(), parent);
	}
}
