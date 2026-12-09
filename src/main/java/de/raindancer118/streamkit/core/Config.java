package de.raindancer118.streamkit.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Everything the player can set. Plain fields because Gson writes and reads them as they are. */
public final class Config {
	public int overlayPort = 25580;

	public boolean hud = true;
	public HudCorner hudCorner = HudCorner.TOP_LEFT;

	public boolean obsEnabled = false;
	public String obsHost = "127.0.0.1";
	public int obsPort = 4455;
	/** obs-websocket's own password; stays on this machine, only its challenge hash is sent to OBS. */
	public String obsPassword = "";
	public boolean obsStartReplayBuffer = true;

	public boolean clipsEnabled = true;
	public int clipCooldownSeconds = 20;
	public boolean clipRevive = true;
	public boolean clipCloseCall = true;
	public boolean clipNewBest = true;
	public boolean clipWin = true;

	public boolean recapPng = true;
	/** Raw chat, titles and sidebar of each game, so new Hypixel wording can be checked. Small files, last 30 kept. */
	public boolean recordSignals = true;

	public enum HudCorner {
		TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static Config load(Path file) {
		try {
			if (Files.exists(file)) {
				Config config = GSON.fromJson(Files.readString(file), Config.class);
				if (config != null) {
					config.sanitise();
					return config;
				}
			}
		} catch (IOException | JsonParseException e) {
			// A broken file falls back to the defaults and is rewritten on the next save.
		}
		return new Config();
	}

	public void save(Path file) throws IOException {
		Files2.writeAtomically(file, GSON.toJson(this));
	}

	private void sanitise() {
		if (overlayPort < 1024 || overlayPort > 65535) {
			overlayPort = 25580;
		}
		if (obsPort < 1 || obsPort > 65535) {
			obsPort = 4455;
		}
		clipCooldownSeconds = Math.max(5, Math.min(300, clipCooldownSeconds));
		if (hudCorner == null) {
			hudCorner = HudCorner.TOP_LEFT;
		}
		if (obsHost == null || obsHost.isBlank()) {
			obsHost = "127.0.0.1";
		}
		if (obsPassword == null) {
			obsPassword = "";
		}
	}
}
