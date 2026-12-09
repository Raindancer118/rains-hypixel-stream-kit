package de.raindancer118.streamkit.zombies;

import java.util.List;
import java.util.Map;

/**
 * Which 3D gun stands in for which Zombies weapon. Hypixel shows each gun as its own vanilla item, so the item is
 * enough to tell them apart; only while a Zombies game is on, so a hoe elsewhere stays a hoe.
 */
public final class WeaponModels {
	private static final Map<String, String> BY_ITEM = Map.ofEntries(
			Map.entry("minecraft:wooden_hoe", "pistol"),
			Map.entry("minecraft:stone_hoe", "rifle"),
			Map.entry("minecraft:iron_hoe", "shotgun"),
			Map.entry("minecraft:golden_hoe", "flamethrower"),
			Map.entry("minecraft:diamond_hoe", "zombie_soaker"),
			Map.entry("minecraft:wooden_shovel", "sniper"),
			Map.entry("minecraft:stone_shovel", "rocket_launcher"),
			Map.entry("minecraft:iron_shovel", "blow_dart"),
			Map.entry("minecraft:golden_shovel", "rainbow_rifle"),
			Map.entry("minecraft:diamond_pickaxe", "zombie_zapper"),
			Map.entry("minecraft:golden_pickaxe", "gold_digger"),
			Map.entry("minecraft:flint_and_steel", "double_barrel"),
			Map.entry("minecraft:shears", "elder_gun"));

	/** Every gun model, as item model ids. */
	public static final List<String> ALL = BY_ITEM.values().stream().sorted().map(WeaponModels::id).toList();

	private volatile boolean active;

	public void active(boolean inZombies) {
		active = inZombies;
	}

	public boolean active() {
		return active;
	}

	/** The item model id to draw instead, or null to leave the item as it is. */
	public String modelFor(String itemId) {
		String gun = active ? BY_ITEM.get(itemId) : null;
		return gun == null ? null : id(gun);
	}

	/** The gun this item stands for in a Zombies game, like {@code pistol}, or null; whether the models are on or not. */
	public static String gun(String itemId) {
		return BY_ITEM.get(itemId);
	}

	private static String id(String gun) {
		return "rainsstreamkit:zombies/" + gun;
	}
}
