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
	/** Guns whose moving part the hand renderer draws on its own: the gun mapped to that part's model. */
	private static final Map<String, String> MOVING = Map.of("pistol", "zombies/pistol_slide", "shotgun", "zombies/shotgun_pump");
	private static final Map<String, Identifier> FRAMES = Map.of(
			"pistol", Identifier.parse("rainsstreamkit:zombies/pistol_frame"),
			"shotgun", Identifier.parse("rainsstreamkit:zombies/shotgun_frame"));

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
	 * Like {@link #model(ItemStack)}, but a Rocket Launcher whose rocket has left shows its empty tube, and in first
	 * person the pistol and the shotgun are drawn without slide and pump, which the hand renderer adds so they move.
	 */
	public static Identifier model(ItemStack stack, ItemOwner owner, ItemDisplayContext context) {
		Identifier model = model(stack);
		if (model != null && context.firstPerson() && FRAMES.containsKey(gun(stack))) {
			return FRAMES.get(gun(stack));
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

	/** The model of the part that moves on its own in first person, like the pistol slide, or null. */
	public static String moving(ItemStack stack) {
		return model(stack) == null ? null : MOVING.get(gun(stack));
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
