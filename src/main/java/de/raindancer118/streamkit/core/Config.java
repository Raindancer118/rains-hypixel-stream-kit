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

	/** The in-game sidebar. Off by default: the stream overlays and the real sidebar usually cover it. */
	public boolean hud = false;
	public HudCorner hudCorner = HudCorner.TOP_LEFT;
	/** Sidebar line keys (see Boards.stats) left out of the HUD and the stats overlay. */
	public java.util.Set<String> hiddenLines = new java.util.LinkedHashSet<>();
	/** After a game, a chat line that opens the stats screen. */
	public boolean recapChat = true;
	/** Teammates on the strat map, only while they are on your screen and not behind a wall. */
	public boolean mapTeammates = true;
	/** 3D guns in place of the hoes and shovels Hypixel hands out in Zombies. */
	public boolean weaponModels = true;
	public boolean recoil = true;
	public boolean reloadTilt = true;
	public boolean casings = true;
	public boolean teammateCasings = true;
	public float casingScale = 1f;
	public boolean gunSounds = true;
	public boolean reloadSounds = true;
	public boolean casingSounds = true;
	public boolean teammateGunSounds = true;
	/** Percent of the normal loudness for shots and reloads. */
	public int gunVolume = 100;
	public int casingVolume = 100;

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

	/** An independent copy for a settings screen to edit before applying. */
	public Config copy() {
		Config copy = GSON.fromJson(GSON.toJson(this), Config.class);
		copy.sanitise();
		return copy;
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
		if (hiddenLines == null) {
			hiddenLines = new java.util.LinkedHashSet<>();
		}
		gunVolume = Math.max(0, Math.min(200, gunVolume));
		casingVolume = Math.max(0, Math.min(200, casingVolume));
		casingScale = Float.isNaN(casingScale) ? 1f : Math.max(0.5f, Math.min(3f, casingScale));
		if (obsPassword == null) {
			obsPassword = "";
		}
	}
}
