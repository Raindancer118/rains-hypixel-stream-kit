package de.raindancer118.streamkit.zombies;

import java.util.Locale;

/**
 * Decides whether the Zombies part may run at all: only on Hypixel and only on a Zombies game server.
 * The location packet alone is not enough, any server can speak the Hypixel Mod API channel.
 */
public final class ZombiesGate {
	private ZombiesGate() {
	}

	/** By address, or by brand when Hypixel is reached through a proxy or a local tunnel. */
	public static boolean hypixel(String address, String brand) {
		if (brand != null && brand.toLowerCase(Locale.ROOT).contains("hypixel")) {
			return true;
		}
		if (address == null) {
			return false;
		}
		String host = address.trim().toLowerCase(Locale.ROOT);
		int port = host.lastIndexOf(':');
		if (port >= 0) {
			host = host.substring(0, port);
		}
		if (host.endsWith(".")) {
			host = host.substring(0, host.length() - 1);
		}
		return host.equals("hypixel.net") || host.endsWith(".hypixel.net");
	}

	/** Hypixel's Zombies modes are ZOMBIES_DEAD_END and friends, all on ARCADE servers. */
	public static boolean zombiesGame(boolean hypixel, String serverType, String mode) {
		return hypixel && "ARCADE".equalsIgnoreCase(serverType)
				&& mode != null && mode.toUpperCase(Locale.ROOT).startsWith("ZOMBIES");
	}
}
