package de.raindancer118.streamkit.mc;

import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.zombies.WeaponModels;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Looks up the gun model for a stack. Runs for every item drawn each frame, so ids are cached per item. */
public final class Guns {
	private static final Map<Item, String> IDS = new ConcurrentHashMap<>();
	private static final Map<String, Identifier> MODELS = new ConcurrentHashMap<>();

	private static final String ROCKET_LAUNCHER = "rocket_launcher";
	private static final Identifier EMPTY_LAUNCHER = Identifier.parse("rainsstreamkit:zombies/rocket_launcher_empty");
	private static final String PISTOL = "pistol";
	private static final Identifier PISTOL_FRAME = Identifier.parse("rainsstreamkit:zombies/pistol_frame");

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

	/**
	 * Like {@link #model(ItemStack)}, but a Rocket Launcher whose rocket has left shows its empty tube, and a pistol
	 * in first person is drawn without its slide, which the hand renderer adds so it can snap back.
	 */
	public static Identifier model(ItemStack stack, ItemOwner owner, ItemDisplayContext context) {
		Identifier model = model(stack);
		if (model != null && context.firstPerson() && PISTOL.equals(gun(stack))) {
			return PISTOL_FRAME;
		}
		LivingEntity holder = owner == null ? null : owner.asLivingEntity();
		if (model == null || holder == null || !ROCKET_LAUNCHER.equals(gun(stack))) {
			return model;
		}
		return loaded(stack, holder) < 1 ? EMPTY_LAUNCHER : model;
	}

	/** How far the holder's next rocket is in the tube, 0 to 1. */
	public static float loaded(ItemStack stack, LivingEntity holder) {
		return StreamKit.get().rockets().loaded(holder.getId(), stack.getDamageValue(), holder.level().getGameTime());
	}

	public static boolean pistol(ItemStack stack) {
		return model(stack) != null && PISTOL.equals(gun(stack));
	}

	public static boolean rocketLauncher(ItemStack stack) {
		return ROCKET_LAUNCHER.equals(gun(stack));
	}

	/** The Zombies gun this stack would be, like {@code pistol}, or null; callers check that a game is on. */
	public static String gun(ItemStack stack) {
		return stack.isEmpty() ? null : WeaponModels.gun(itemId(stack));
	}

	private static String itemId(ItemStack stack) {
		return IDS.computeIfAbsent(stack.getItem(), item -> BuiltInRegistries.ITEM.getKey(item).toString());
	}
}
