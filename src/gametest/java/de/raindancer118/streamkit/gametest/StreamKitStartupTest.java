package de.raindancer118.streamkit.gametest;

import com.mojang.brigadier.tree.CommandNode;
import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.compat.ModMenuIntegration;
import de.raindancer118.streamkit.core.Config;
import de.raindancer118.streamkit.mc.SettingsScreen;
import de.raindancer118.streamkit.mc.StatsScreen;
import de.raindancer118.streamkit.zombies.ShotTracker;
import de.raindancer118.streamkit.zombies.ZombiesModule;
import de.raindancer118.streamkit.zombies.map.StratMap;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyMapping;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Boots a real client, joins a world, plays a staged Zombies game through the module and drives
 * every surface: HUD, chat recap, stats screen, settings, overlay server and recap PNG. Screenshots
 * land in {@code build/run/clientGameTest/screenshots} for a human to look at.
 */
public class StreamKitStartupTest implements FabricClientGameTest {
	private static final List<String> SUBCOMMANDS = List.of("settings", "clip", "hud", "url", "recap", "reset");

	@Override
	public void runTest(ClientGameTestContext context) {
		context.waitTick();
		context.runOnClient(client -> {
			if (StreamKit.get() == null) {
				throw new AssertionError("Client initialiser did not run");
			}
			List<String> keys = Arrays.stream(client.options.keyMappings).map(KeyMapping::getName).toList();
			if (!keys.containsAll(List.of("key.rainsstreamkit.clip", "key.rainsstreamkit.open"))) {
				throw new AssertionError("Keybinds missing: " + keys);
			}
			if (!(new ModMenuIntegration().getModConfigScreenFactory().create(null) instanceof SettingsScreen)) {
				throw new AssertionError("Mod Menu does not open the settings");
			}
			if (StreamKit.get().overlayUrl() == null) {
				throw new AssertionError("Overlay server did not start: " + StreamKit.get().serverError());
			}
		});

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			StreamKit mod = StreamKit.get();
			context.waitTick();
			context.runOnClient(client -> {
				CommandNode<FabricClientCommandSource> rsk = ClientCommands.getActiveDispatcher().getRoot().getChild("sk");
				if (rsk == null) {
					throw new AssertionError("/sk is not registered");
				}
				if (ClientCommands.getActiveDispatcher().getRoot().getChild("rsk") == null) {
					throw new AssertionError("/rsk alias is missing");
				}
				for (String sub : SUBCOMMANDS) {
					if (rsk.getChild(sub) == null) {
						throw new AssertionError("/sk " + sub + " is missing");
					}
				}
				Config config = mod.config().copy();
				config.hud = true;
				mod.apply(config);
			});

			// A Zombies game as Hypixel would tell it: location, round titles, chat, shots.
			context.runOnClient(client -> {
				ZombiesModule z = mod.zombies();
				z.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End");
				for (int round = 1; round <= 6; round++) {
					z.title("§cRound " + round);
					z.chat("+50 Gold");
					z.chat("+10 Gold (Window Repair)");
					for (int shot = 0; shot < 12; shot++) {
						z.shot(new ShotTracker.Outcome(round * 100 + shot, shot % 3 == 0 ? "Shotgun" : "Pistol", shot % 4 != 0, shot % 5 == 0));
					}
				}
				z.chat("Alpha_Bravo was knocked down by Zombie in Office! You have 20s to revive them!");
				z.chat(client.getUser().getName() + " revived Alpha_Bravo!");
				z.chat("You found Zombie Zapper in the Lucky Chest! You have 10s to claim it before it disappears!");
			});
			// Real packets for the recording: a sound and a slot update, as Hypixel sends for every shot.
			world.getServer().runCommand("playsound minecraft:entity.generic.explode master @a");
			world.getServer().runCommand("give @a minecraft:stone_hoe");
			context.waitTicks(20);
			context.runOnClient(client -> {
				if (mod.zombies().live() == null) {
					throw new AssertionError("The staged game is not live");
				}
			});
			context.takeScreenshot("rsk_hud_live");

			context.setScreen(() -> new StatsScreen(mod, null));
			context.waitTicks(3);
			context.takeScreenshot("rsk_stats_live");
			context.setScreen(() -> null);

			context.runOnClient(client -> {
				mod.zombies().title("§cRound 7");
				mod.zombies().title("§cGame Over!");
				mod.zombies().chat("You made it to Round 7!");
			});
			context.waitFor(client -> mod.zombies().lastGame() != null && mod.zombies().live() == null);
			context.waitTicks(10);
			context.takeScreenshot("rsk_chat_recap");

			// The chat line's click runs /sk; the same path must open the stats.
			context.runOnClient(client -> client.player.connection.sendUnattendedCommand("sk", null));
			context.waitFor(client -> client.gui.screen() instanceof StatsScreen);
			context.waitTicks(3);
			context.takeScreenshot("rsk_stats_game");
			// The alias reaches the same subcommands.
			context.setScreen(() -> null);
			context.runOnClient(client -> client.player.connection.sendUnattendedCommand("rsk settings", null));
			context.waitFor(client -> client.gui.screen() instanceof SettingsScreen);
			for (StatsScreen.Page page : List.of(StatsScreen.Page.HISTORY, StatsScreen.Page.BESTS, StatsScreen.Page.TONIGHT)) {
				context.setScreen(() -> new StatsScreen(mod, null).show(page));
				context.waitTicks(3);
				context.takeScreenshot("rsk_stats_" + page.name().toLowerCase());
			}
			for (int n = 0; n < 5; n++) {
				int index = n;
				context.setScreen(() -> new SettingsScreen(mod, null).showPage(index));
				context.waitTicks(3);
				context.takeScreenshot("rsk_settings_" + n);
			}
			context.setScreen(() -> null);

			context.runOnClient(client -> {
				String state = get(mod.overlayUrl() + "api/state");
				if (!state.contains("\"round\":7") || !state.contains("\"recap\"")) {
					throw new AssertionError("Overlay state does not have the finished game: " + state);
				}
				if (!get(mod.overlayUrl() + "api/demo").contains("\"views\"")) {
					throw new AssertionError("Overlay demo has no views");
				}
				if (!get(mod.overlayUrl() + "overlay/stats").contains("overlay.js")) {
					throw new AssertionError("Overlay page not served");
				}
			});
			context.waitFor(client -> Files.exists(mod.zombies().latestRecap()), 200);
			Path recap = mod.zombies().latestRecap();
			if (!Files.exists(recap)) {
				throw new AssertionError("No recap PNG at " + recap);
			}

			recording(context);
			strategyMap(context, world, mod);
		}
	}

	/** The staged game ran in a real world, so its recording must hold real packets and the snapshots. */
	private static void recording(ClientGameTestContext context) {
		Path dir = context.computeOnClient(client -> client.gameDirectory.toPath().resolve("rainsstreamkit/recordings"));
		try (var files = Files.list(dir)) {
			Path newest = files.filter(p -> p.toString().endsWith(".jsonl.gz")).max(java.util.Comparator.naturalOrder())
					.orElseThrow(() -> new AssertionError("No recording in " + dir));
			String text;
			try (var in = new java.util.zip.GZIPInputStream(Files.newInputStream(newest))) {
				text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
			}
			for (String kind : List.of("pkt", "gun", "hotbar", "you", "shot", "chat")) {
				if (!text.contains("\"k\":\"" + kind + "\"")) {
					throw new AssertionError("Recording has no " + kind + " lines: " + newest);
				}
			}
			if (!text.contains("ClientboundSoundPacket") || !text.contains("stone_hoe")) {
				throw new AssertionError("Recording misses the sound or the slot update: " + newest);
			}
			Files.copy(newest, dir.getParent().getParent().resolve("screenshots/rsk_recording.jsonl.gz"),
					java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	/** A small walled arena with holograms and a spawn, learned by the scanner like a Zombies map. */
	private static void strategyMap(ClientGameTestContext context, TestSingleplayerContext world, StreamKit mod) {
		for (String cmd : List.of(
				"fill ~-12 ~-1 ~-12 ~12 ~-1 ~12 minecraft:stone",
				"fill ~-12 ~ ~-12 ~12 ~2 ~-12 minecraft:oak_planks",
				"fill ~-12 ~ ~12 ~12 ~2 ~12 minecraft:oak_planks",
				"fill ~-12 ~ ~-12 ~-12 ~2 ~12 minecraft:oak_planks",
				"fill ~12 ~ ~-12 ~12 ~2 ~12 minecraft:oak_planks",
				"fill ~3 ~ ~-12 ~3 ~2 ~4 minecraft:stone_bricks",
				"fill ~-12 ~ ~-2 ~-12 ~1 ~2 minecraft:air",
				"fill ~1 ~4 ~-12 ~12 ~4 ~12 minecraft:spruce_planks",
				"fill ~4 ~-1 ~4 ~8 ~-1 ~8 minecraft:gold_block")) {
			world.getServer().runCommand("execute at @p run " + cmd);
		}
		context.waitTicks(10);
		context.runOnClient(client -> mod.maps().enter("Gametest Arena"));
		for (String cmd : List.of(
				"summon minecraft:armor_stand ~6 ~ ~6 {Invisible:1b,NoGravity:1b,CustomNameVisible:1b,CustomName:\"Lucky Chest\"}",
				"summon minecraft:armor_stand ~-6 ~0.3 ~6 {Invisible:1b,NoGravity:1b,CustomNameVisible:1b,CustomName:\"Shotgun\"}",
				"summon minecraft:armor_stand ~-6 ~ ~6 {Invisible:1b,NoGravity:1b,CustomNameVisible:1b,CustomName:\"900 Gold\"}")) {
			world.getServer().runCommand("execute at @p run " + cmd);
		}
		for (int n = 0; n < 6; n++) {
			world.getServer().runCommand("execute at @p run summon minecraft:husk ~-6 ~ ~-6 {NoAI:1b,Silent:1b}");
		}
		// Walk the corners: the map frames the area you have been in.
		for (String step : List.of("~-10 ~ ~-10", "~20 ~ ~", "~ ~ ~20", "~-20 ~ ~", "~10 ~ ~-10")) {
			world.getServer().runCommand("execute as @p at @s run tp @s " + step);
			context.waitTicks(15);
		}
		context.waitFor(client -> {
			StratMap map = mod.maps().current();
			return map != null && !map.floors().levels().isEmpty() && map.markers().all().size() >= 2 && !map.spawns().points().isEmpty();
		}, 400);
		context.runOnClient(client -> {
			StratMap map = mod.maps().current();
			if (map.terrain().bounds() == null || map.terrain().bounds().width() < 25) {
				throw new AssertionError("Terrain not scanned: " + map.terrain().bounds());
			}
			List<String> kinds = map.markers().all().stream().map(m -> m.kind().name()).sorted().toList();
			if (!kinds.equals(List.of("CHEST", "SHOP"))) {
				throw new AssertionError("Holograms not learned as chest and shop: " + kinds);
			}
			mod.maps().publish(client.player.getBlockY(), client.player.getX(), client.player.getZ(), client.player.getYRot());
			String state = get(mod.overlayUrl() + "api/state");
			if (!state.contains("\"Gametest Arena\"")) {
				throw new AssertionError("Map not in the overlay state: " + state);
			}
			int floor = map.floors().nearest(client.player.getBlockY());
			var view = map.view(floor, client.player.getX(), client.player.getZ());
			String png = mod.overlayUrl() + "api/map.png?map=Gametest%20Arena&floor=" + floor + "&roofs=1&x=" + view.minX() + "&z=" + view.minZ()
					+ "&w=" + view.width() + "&h=" + view.height() + "&px=8";
			try (HttpClient http = HttpClient.newHttpClient()) {
				HttpResponse<byte[]> res = http.send(HttpRequest.newBuilder(URI.create(png)).build(), HttpResponse.BodyHandlers.ofByteArray());
				if (res.statusCode() != 200) {
					throw new AssertionError("Map PNG not served: " + res.statusCode());
				}
				// Kept next to the screenshots so the overlay picture can be looked at too.
				Path out = client.gameDirectory.toPath().resolve("screenshots/rsk_overlay_map.png");
				Files.createDirectories(out.getParent());
				Files.write(out, res.body());
			} catch (java.io.IOException | InterruptedException e) {
				throw new AssertionError("Map PNG failed", e);
			}
		});
		context.setScreen(() -> new StatsScreen(mod, null).show(StatsScreen.Page.MAP));
		context.waitTicks(5);
		context.takeScreenshot("rsk_stats_map");
		context.setScreen(() -> new StatsScreen(mod, null).show(StatsScreen.Page.MAP).withRoofs());
		context.waitTicks(5);
		context.takeScreenshot("rsk_stats_map_roofs");
		context.setScreen(() -> null);
		context.runOnClient(client -> mod.maps().leave());
		context.waitFor(client -> Files.exists(client.gameDirectory.toPath().resolve("rainsstreamkit/maps/Gametest Arena/terrain.bin.gz")), 100);
	}

	private static String get(String url) {
		try (HttpClient http = HttpClient.newHttpClient()) {
			return http.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString()).body();
		} catch (Exception e) {
			throw new AssertionError("GET " + url + " failed", e);
		}
	}
}
