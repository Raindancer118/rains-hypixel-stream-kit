package de.raindancer118.streamkit.gametest;

import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.zombies.WeaponModels;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.item.MissingItemModel;
import net.minecraft.resources.Identifier;

import java.util.List;

/** Holds every Zombies gun once: checks each 3D model loads and screenshots hand, third person and inventory. */
public class WeaponModelsPreviewTest implements FabricClientGameTest {
	/** Hypixel's stand-in items, hotbar first, then the top inventory row. */
	private static final List<String> ITEMS = List.of(
			"wooden_hoe", "stone_hoe", "iron_hoe", "golden_hoe", "diamond_hoe", "wooden_shovel", "stone_shovel",
			"iron_shovel", "golden_shovel", "diamond_pickaxe", "golden_pickaxe", "flint_and_steel", "shears");

	@Override
	public void runTest(ClientGameTestContext context) {
		StreamKit mod = StreamKit.get();
		context.runOnClient(client -> {
			for (String model : WeaponModels.ALL) {
				Identifier id = Identifier.parse(model);
				if (client.getModelManager().getItemModel(id) instanceof MissingItemModel) {
					throw new AssertionError("Gun model did not load: " + id);
				}
			}
		});

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getServer().runCommand("gamemode survival @a");
			world.getServer().runCommand("time set noon");
			world.getServer().runCommand("weather clear");
			for (int i = 0; i < ITEMS.size(); i++) {
				String slot = i < 9 ? "hotbar." + i : "inventory." + (i - 9);
				world.getServer().runCommand("item replace entity @a " + slot + " with minecraft:" + ITEMS.get(i));
			}
			context.runOnClient(client -> mod.weaponModels().active(true));
			context.waitTicks(20);
			for (int i = 0; i < 9; i++) {
				int slot = i;
				context.runOnClient(client -> client.player.getInventory().setSelectedSlot(slot));
				// shovels and pickaxes swing back up slower than hoes after a swap
				context.waitTicks(40);
				context.takeScreenshot("rsk_gun_hand_" + ITEMS.get(slot));
			}
			context.runOnClient(client -> {
				client.player.getInventory().setSelectedSlot(5);
				client.player.setXRot(0);
				client.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			});
			context.waitTicks(40);
			context.takeScreenshot("rsk_gun_third_person_front");
			context.runOnClient(client -> {
				client.player.getInventory().setSelectedSlot(1);
				client.player.setXRot(15);
				client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			});
			context.waitTicks(40);
			context.takeScreenshot("rsk_gun_third_person_back");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
			// Mid-reload: Hypixel puts damage on the gun and lets it run out as the clip refills.
			context.runOnClient(client -> {
				client.options.setCameraType(CameraType.FIRST_PERSON);
				client.player.setXRot(0);
				client.player.getInventory().setSelectedSlot(1);
			});
			world.getServer().runCommand("item replace entity @a hotbar.1 with minecraft:stone_hoe[damage=120]");
			context.waitTicks(3);
			world.getServer().runCommand("item replace entity @a hotbar.1 with minecraft:stone_hoe[damage=80]");
			context.waitTicks(8);
			context.runOnClient(client -> {
				if (StreamKit.get().reload().tilt(1) != 1f) {
					throw new AssertionError("A damaged gun did not tilt into its reload");
				}
			});
			context.takeScreenshot("rsk_gun_reload");
			world.getServer().runCommand("item replace entity @a hotbar.1 with minecraft:stone_hoe");
			context.waitTicks(10);
			context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
			context.waitTicks(5);
			context.takeScreenshot("rsk_gun_inventory");
			context.setScreen(() -> null);
			context.runOnClient(client -> mod.weaponModels().active(false));
		}
	}
}
