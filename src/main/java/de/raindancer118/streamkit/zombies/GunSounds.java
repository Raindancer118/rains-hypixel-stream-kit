package de.raindancer118.streamkit.zombies;

import java.util.List;
import java.util.Set;

/**
 * Hypixel's shot sounds, measured in real games: pistol and practice gun a high iron golem hurt, rifle a high
 * {@code fireworks.largeblast}, sniper a low firework blast_far, shotgun a high generic explode, zombie zapper a low
 * flint and steel. Each reload starts with a low horse gallop. Both are
 * given to whoever stands where they play, and swapped for that gun's own sound.
 */
public final class GunSounds {
	public static final Set<String> SHOT_EVENTS = Set.of("gun.pistol", "gun.rifle", "gun.sniper", "gun.shotgun",
			"gun.double_barrel", "gun.rocket_launcher", "gun.flamethrower", "gun.zombie_soaker", "gun.zombie_zapper",
			"gun.elder_gun", "gun.gold_digger", "gun.rainbow_rifle", "gun.blow_dart");
	/** The shotgun's pump being racked after a shot. */
	public static final String PUMP_EVENT = "gun.shotgun_pump";
	public static final Set<String> RELOAD_EVENTS = Set.of("reload.mag", "reload.rifle", "reload.bolt", "reload.shells", "reload.click");
	/** Sounds play at the shooter's eyes; anyone further than this away did not fire it. */
	private static final double REACH = 4;

	/** {@code id} is the shooter's entity id, so the caller can find who fired; -1 when it does not matter. */
	public record Shooter(String gun, double x, double y, double z, boolean self, int id) {
		public Shooter(String gun, double x, double y, double z, boolean self) {
			this(gun, x, y, z, self, -1);
		}
	}

	public record Play(String event, String gun, boolean self, boolean shot, int shooter) {
		public Play(String event, String gun, boolean self, boolean shot) {
			this(event, gun, self, shot, -1);
		}
	}

	private GunSounds() {
	}

	/** The sound to play instead, or null to keep the original. */
	public static Play replace(String sound, float pitch, double x, double y, double z, List<Shooter> shooters) {
		boolean shot = sound.endsWith(":fireworks.largeblast")
				|| sound.endsWith(":entity.iron_golem.hurt") && pitch > 2f
				|| sound.endsWith(":entity.firework_rocket.blast_far") && pitch < 0.75f
				|| sound.endsWith(":entity.generic.explode") && pitch > 2f;
		boolean zap = sound.endsWith(":item.flintandsteel.use") && pitch < 0.75f;
		shot |= zap;
		boolean reload = sound.endsWith(":entity.horse.gallop") && pitch < 0.75f;
		if (!shot && !reload) {
			return null;
		}
		Shooter nearest = null;
		double best = REACH * REACH;
		for (Shooter s : shooters) {
			double d = (s.x - x) * (s.x - x) + (s.y - y) * (s.y - y) + (s.z - z) * (s.z - z);
			if (d <= best) {
				best = d;
				nearest = s;
			}
		}
		if (nearest == null || zap && !nearest.gun.equals("zombie_zapper")) {
			return null;
		}
		String kind = shot ? null : reloadKind(nearest.gun);
		if (!shot && kind == null) {
			return null;
		}
		String event = shot ? "gun." + nearest.gun : "reload." + kind;
		return new Play("rainsstreamkit:" + event, nearest.gun, nearest.self, shot, nearest.id);
	}

	private static String reloadKind(String gun) {
		return switch (gun) {
			case "shotgun", "double_barrel" -> "shells";
			case "rifle" -> "rifle";
			case "sniper" -> "bolt";
			// no recording sounded right yet, Hypixel's own stays
			case "rocket_launcher" -> null;
			case "flamethrower", "zombie_soaker", "blow_dart" -> "click";
			default -> "mag";
		};
	}

	/** Whether the mod plays its own sound for this, or leaves Hypixel's. */
	public static boolean swaps(Play play, de.raindancer118.streamkit.core.Config config) {
		boolean wanted = play.shot() ? config.gunSounds : config.reloadSounds;
		return wanted && (play.self() || config.teammateGunSounds);
	}

	/** Whether this shot throws out a casing. */
	public static boolean ejects(Play play, de.raindancer118.streamkit.core.Config config) {
		return play.shot() && config.casings && (play.self() || config.teammateCasings);
	}
}
