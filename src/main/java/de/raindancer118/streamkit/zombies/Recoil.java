package de.raindancer118.streamkit.zombies;

import java.util.Map;

/** The kick of the own gun after a shot: straight back at once, then easing home over a few ticks. */
public final class Recoil {
	static final int SETTLE_TICKS = 5;
	private static final Map<String, Float> STRENGTH = Map.ofEntries(
			Map.entry("pistol", 0.6f), Map.entry("rifle", 0.7f), Map.entry("shotgun", 1.0f),
			Map.entry("double_barrel", 1.1f), Map.entry("sniper", 1.2f), Map.entry("rocket_launcher", 1.4f),
			Map.entry("flamethrower", 0.25f), Map.entry("zombie_soaker", 0.3f), Map.entry("blow_dart", 0.35f),
			Map.entry("zombie_zapper", 0.5f), Map.entry("elder_gun", 0.8f), Map.entry("gold_digger", 0.5f),
			Map.entry("rainbow_rifle", 0.6f));

	private int age = Integer.MAX_VALUE / 2;
	private float strength;

	public void fire(String gun) {
		strength = STRENGTH.getOrDefault(gun, 0.6f);
		age = 0;
	}

	public void tick() {
		if (age < SETTLE_TICKS) {
			age++;
		}
	}

	public float strength() {
		return strength;
	}

	/** How far the gun is kicked back now, 0 at rest, about the gun's strength at the peak. */
	public float kick(float partial) {
		float t = Math.min(age + partial, SETTLE_TICKS);
		if (t < 1) {
			return strength * t;
		}
		float back = (t - 1) / (SETTLE_TICKS - 1);
		return strength * (1 - back * back * (3 - 2 * back));
	}
}
