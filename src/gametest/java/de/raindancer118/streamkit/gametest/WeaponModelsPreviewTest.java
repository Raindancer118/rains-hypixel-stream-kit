package de.raindancer118.streamkit.gametest;

import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.zombies.GunSounds;
import de.raindancer118.streamkit.zombies.WeaponModels;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.item.MissingItemModel;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.stream.Stream;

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
			for (String model : Stream.concat(WeaponModels.ALL.stream(), Stream.of("rainsstreamkit:zombies/rocket",
					"rainsstreamkit:zombies/rocket_launcher_empty", "rainsstreamkit:zombies/rocket_launcher_round")).toList()) {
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
			shotSoundKicksTheGun(context, mod);
			rocketLeavesAndComesBackOnReload(context, world, mod);
			if (System.getenv("RSK_CASING_DEMO") != null) {
				casingDemo(context, world, mod);
			}
			context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
			context.waitTicks(5);
			context.takeScreenshot("rsk_gun_inventory");
			context.setScreen(() -> null);
			context.runOnClient(client -> mod.weaponModels().active(false));
		}
	}

	/** Hypixel's shared shot sound at the own eyes: replaced by the sniper's own sound, and the sniper kicks back. */
	private static void shotSoundKicksTheGun(ClientGameTestContext context, StreamKit mod) {
		context.runOnClient(client -> {
			for (String event : Stream.of(GunSounds.SHOT_EVENTS.stream(), GunSounds.RELOAD_EVENTS.stream(),
					Stream.of("casing.brass", "casing.shell", GunSounds.PUMP_EVENT)).flatMap(e -> e).toList()) {
				if (client.getSoundManager().getSoundEvent(Identifier.fromNamespaceAndPath("rainsstreamkit", event)) == null) {
					throw new AssertionError("Sound not registered: " + event);
				}
			}
			mod.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End", "gametest");
			client.player.getInventory().setSelectedSlot(5);
			client.player.setXRot(0);
		});
		context.waitTicks(40);
		context.runOnClient(client -> {
			Vec3 eye = client.player.getEyePosition();
			ClientboundSoundPacket blast = new ClientboundSoundPacket(
					Holder.direct(SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace("fireworks.largeblast"))),
					SoundSource.MASTER, eye.x, eye.y, eye.z, 1f, 2.4920635f, 0L);
			if (!mod.gunSound(blast)) {
				throw new AssertionError("The shot sound was not replaced");
			}
			if (mod.recoil().kick(1f) <= 0) {
				throw new AssertionError("The own shot did not kick the gun back");
			}
			// the sniper's real shot comes as a registry sound, not a direct one
			ClientboundSoundPacket far = new ClientboundSoundPacket(
					BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.FIREWORK_ROCKET_BLAST_FAR),
					SoundSource.MASTER, eye.x, eye.y, eye.z, 1f, 0.4920635f, 0L);
			if (!mod.gunSound(far)) {
				throw new AssertionError("The sniper's registry shot sound was not replaced");
			}
		});
		// a frozen test frame has no partial tick: one tick in, the kick is at its peak
		context.waitTick();
		context.takeScreenshot("rsk_gun_recoil");
		casingsFlyAndLand(context, mod);
		context.runOnClient(client -> mod.location(null, null, null, null));
		context.waitTicks(10);
	}

	/** The rocket flies out with the shot, the tube stays empty, and the next one slides in late in the reload. */
	private static void rocketLeavesAndComesBackOnReload(ClientGameTestContext context, TestSingleplayerContext world, StreamKit mod) {
		context.runOnClient(client -> {
			mod.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End", "gametest");
			client.player.getInventory().setSelectedSlot(6);
			client.player.setXRot(-5);
		});
		context.waitTicks(40);
		fire(context, mod, SoundEvents.IRON_GOLEM_HURT);
		context.runOnClient(client -> {
			if (mod.rockets().flights().size() != 1) {
				throw new AssertionError("The shot did not launch a rocket: " + mod.rockets().flights().size());
			}
			assertLauncher(client, "rocket_launcher_empty", "after the shot");
		});
		context.waitTicks(2);
		context.takeScreenshot("rsk_rocket_flying");
		world.getServer().runCommand("item replace entity @a hotbar.6 with minecraft:stone_shovel[damage=40]");
		context.waitTicks(4);
		context.runOnClient(client -> assertLauncher(client, "rocket_launcher_empty", "early in the reload"));
		world.getServer().runCommand("item replace entity @a hotbar.6 with minecraft:stone_shovel[damage=16]");
		context.waitTicks(6);
		context.runOnClient(client -> {
			float loaded = de.raindancer118.streamkit.mc.Guns.loaded(client.player.getMainHandItem(), client.player);
			if (loaded <= 0 || loaded >= 1) {
				throw new AssertionError("The rocket is not sliding in late in the reload: " + loaded);
			}
		});
		context.takeScreenshot("rsk_rocket_reload");
		world.getServer().runCommand("item replace entity @a hotbar.6 with minecraft:stone_shovel");
		context.waitTicks(4);
		context.runOnClient(client -> {
			assertLauncher(client, "rocket_launcher", "after the reload");
			mod.location(null, null, null, null);
		});
		context.waitTicks(10);
	}

	private static void assertLauncher(Minecraft client, String model, String when) {
		Identifier shown = de.raindancer118.streamkit.mc.Guns.model(client.player.getMainHandItem(), client.player,
				net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
		if (shown == null || !shown.getPath().equals("zombies/" + model)) {
			throw new AssertionError("Launcher shows " + shown + " " + when + ", expected " + model);
		}
	}

	/** Pistol, rifle and shotgun fire with their real Hypixel sounds; each throws one casing that lands on the floor. */
	private static void casingsFlyAndLand(ClientGameTestContext context, StreamKit mod) {
		casingLeavesThePistolPort(context, mod);
		shotgunPumpThrowsTheShell(context, mod);
		context.runOnClient(client -> {
			Object[][] shots = {{0, SoundEvents.IRON_GOLEM_HURT}, {1, null}, {2, SoundEvents.GENERIC_EXPLODE.value()}};
			for (Object[] shot : shots) {
				client.player.getInventory().setSelectedSlot((Integer) shot[0]);
				Vec3 eye = client.player.getEyePosition();
				Holder<SoundEvent> sound = shot[1] == null
						? Holder.direct(SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace("fireworks.largeblast")))
						: BuiltInRegistries.SOUND_EVENT.wrapAsHolder((SoundEvent) shot[1]);
				if (!mod.gunSound(new ClientboundSoundPacket(sound, SoundSource.MASTER, eye.x, eye.y, eye.z, 1f, 2.4920635f, 0L))) {
					throw new AssertionError("Shot from slot " + shot[0] + " was not recognised");
				}
			}
			// two sniper shots, the port and pump checks, then pistol and rifle; the shotgun's shell waits for the pump
			if (mod.casings().all().size() != 6) {
				throw new AssertionError("Expected 6 casings, got " + mod.casings().all().size());
			}
			client.player.getInventory().setSelectedSlot(2);
		});
		context.waitTicks(2);
		context.takeScreenshot("rsk_casing_flying");
		context.waitTicks(40);
		context.runOnClient(client -> {
			if (!mod.casings().all().stream().allMatch(c -> c.resting())) {
				throw new AssertionError("Casings did not come to rest on the floor");
			}
			client.player.setXRot(65);
			client.player.setYRot(client.player.getYRot() + 50);
		});
		context.waitTicks(2);
		context.takeScreenshot("rsk_casing_floor");
		context.runOnClient(client -> {
			client.player.setXRot(0);
			client.player.setYRot(client.player.getYRot() - 50);
		});
	}

	/** The pistol in hand is drawn without its slide, the slide snaps back, and the case starts at the drawn port. */
	private static void casingLeavesThePistolPort(ClientGameTestContext context, StreamKit mod) {
		double[] spawnY = new double[1];
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
		context.waitTicks(10);
		context.runOnClient(client -> {
			Identifier fp = de.raindancer118.streamkit.mc.Guns.model(client.player.getMainHandItem(), client.player,
					net.minecraft.world.item.ItemDisplayContext.FIRST_PERSON_RIGHT_HAND);
			if (fp == null || !fp.getPath().equals("zombies/pistol_frame")) {
				throw new AssertionError("First-person pistol is " + fp + ", expected the frame without its slide");
			}
			Vec3 port = mod.drawnPort(client, "pistol");
			if (port == null) {
				throw new AssertionError("The hand renderer did not note the pistol's port");
			}
			Vec3 eye = client.player.getEyePosition();
			// in front of the eyes, low and to the right, where the gun is drawn
			Vec3 rel = port.subtract(eye);
			Vec3 look = client.player.getViewVector(1f);
			double yaw = Math.toRadians(client.player.getYRot());
			Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
			if (rel.dot(look) < 0.3 || rel.dot(look) > 1.2 || rel.y > 0 || rel.dot(right) < 0.2 || port.distanceTo(eye) > 1.5) {
				throw new AssertionError("The port is far from the eyes: " + port.distanceTo(eye));
			}
			int before = mod.casings().all().size();
			mod.gunSound(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.IRON_GOLEM_HURT),
					SoundSource.MASTER, eye.x, eye.y, eye.z, 1f, 2.4920635f, 0L));
			var casing = mod.casings().all().get(before);
			double off = port.distanceTo(new Vec3(casing.x, casing.y, casing.z));
			if (off > 1e-3) {
				throw new AssertionError("The case did not start at the port, off by " + off);
			}
			spawnY[0] = casing.y;
			if (de.raindancer118.streamkit.zombies.Ports.slideBack(mod.recoil().kick(1f), mod.recoil().strength()) <= 0) {
				throw new AssertionError("The slide did not move back with the shot");
			}
		});
		context.waitTick();
		context.takeScreenshot("rsk_pistol_slide_back");
		context.waitTicks(2);
		context.runOnClient(client -> {
			var casing = mod.casings().all().getLast();
			if (casing.y <= spawnY[0] + 0.1) {
				throw new AssertionError("The case does not fly up out of the port: " + (casing.y - spawnY[0]));
			}
		});
	}

	/** The shotgun keeps its shell until the pump is racked back, then throws it from the drawn port. */
	private static void shotgunPumpThrowsTheShell(ClientGameTestContext context, StreamKit mod) {
		int[] before = new int[1];
		context.runOnClient(client -> client.player.getInventory().setSelectedSlot(2));
		context.waitTicks(10);
		context.runOnClient(client -> {
			Identifier fp = de.raindancer118.streamkit.mc.Guns.model(client.player.getMainHandItem(), client.player,
					net.minecraft.world.item.ItemDisplayContext.FIRST_PERSON_RIGHT_HAND);
			if (fp == null || !fp.getPath().equals("zombies/shotgun_frame")) {
				throw new AssertionError("First-person shotgun is " + fp + ", expected the frame without its pump");
			}
			before[0] = mod.casings().all().size();
			Vec3 eye = client.player.getEyePosition();
			mod.gunSound(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.GENERIC_EXPLODE.value()),
					SoundSource.MASTER, eye.x, eye.y, eye.z, 1f, 2.4920635f, 0L));
			if (mod.casings().all().size() != before[0]) {
				throw new AssertionError("The shell left before the pump was racked");
			}
		});
		context.waitTicks(de.raindancer118.streamkit.zombies.Pump.EJECT - 1);
		context.takeScreenshot("rsk_shotgun_pump_back");
		context.waitTicks(2);
		context.runOnClient(client -> {
			if (mod.casings().all().size() != before[0] + 1) {
				throw new AssertionError("Racking the pump did not throw the shell");
			}
		});
		context.waitTicks(de.raindancer118.streamkit.zombies.Pump.HOME - de.raindancer118.streamkit.zombies.Pump.EJECT);
		context.runOnClient(client -> {
			if (mod.pump().back(client.level.getGameTime(), 0) != 0) {
				throw new AssertionError("The pump did not come home");
			}
		});
	}

	/** Frame by frame for a clip: one pistol shot, then a rifle firing at Hypixel's rate of one shot every 4 ticks. */
	private static void casingDemo(ClientGameTestContext context, TestSingleplayerContext world, StreamKit mod) {
		world.getServer().runCommand("fill ~-6 ~-1 ~-6 ~6 ~-1 ~6 minecraft:smooth_stone");
		context.runOnClient(client -> {
			mod.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End", "gametest");
			client.player.getInventory().setSelectedSlot(0);
			client.player.setXRot(20);
		});
		context.waitTicks(40);
		fire(context, mod, SoundEvents.IRON_GOLEM_HURT);
		for (int frame = 0; frame < 30; frame++) {
			context.takeScreenshot("rsk_demo_single_" + String.format("%02d", frame));
			context.waitTick();
		}
		context.runOnClient(client -> {
			mod.casings().clear();
			client.player.getInventory().setSelectedSlot(1);
		});
		context.waitTicks(40);
		for (int frame = 0; frame < 60; frame++) {
			if (frame % 4 == 0 && frame < 32) {
				fire(context, mod, null);
			}
			context.takeScreenshot("rsk_demo_rifle_" + String.format("%02d", frame));
			context.waitTick();
		}
		context.runOnClient(client -> {
			mod.casings().clear();
			client.player.setXRot(10);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		context.waitTicks(20);
		for (int frame = 0; frame < 60; frame++) {
			if (frame % 4 == 0 && frame < 32) {
				fire(context, mod, null);
			}
			context.takeScreenshot("rsk_demo_third_" + String.format("%02d", frame));
			context.waitTick();
		}
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.FIRST_PERSON);
			mod.location(null, null, null, null);
		});
	}

	private static void fire(ClientGameTestContext context, StreamKit mod, SoundEvent registered) {
		context.runOnClient(client -> {
			Vec3 eye = client.player.getEyePosition();
			Holder<SoundEvent> sound = registered == null
					? Holder.direct(SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace("fireworks.largeblast")))
					: BuiltInRegistries.SOUND_EVENT.wrapAsHolder(registered);
			mod.gunSound(new ClientboundSoundPacket(sound, SoundSource.MASTER, eye.x, eye.y, eye.z, 1f, 2.4920635f, 0L));
		});
	}
}
