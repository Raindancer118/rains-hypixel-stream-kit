package de.raindancer118.streamkit.mc;

import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.zombies.WeaponModels;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Looks up the gun model for a stack. Runs for every item drawn each frame, so ids are cached per item. */
public final class Guns {
	private static final Map<Item, String> IDS = new ConcurrentHashMap<>();
	private static final Map<String, Identifier> MODELS = new ConcurrentHashMap<>();

	private Guns() {
	}

	/** The gun model to draw for this stack, or null while the guns are off or it is no gun. */
	public static Identifier model(ItemStack stack) {
		StreamKit kit = StreamKit.get();
		if (kit == null || !kit.weaponModels().active() || stack.isEmpty()) {
			return null;
		}
		String gun = kit.weaponModels().modelFor(itemId(stack));
		return gun == null ? null : MODELS.computeIfAbsent(gun, Identifier::parse);
	}

	/** The Zombies gun this stack would be, like {@code pistol}, or null; callers check that a game is on. */
	public static String gun(ItemStack stack) {
		return stack.isEmpty() ? null : WeaponModels.gun(itemId(stack));
	}

	private static String itemId(ItemStack stack) {
		return IDS.computeIfAbsent(stack.getItem(), item -> BuiltInRegistries.ITEM.getKey(item).toString());
	}
}
