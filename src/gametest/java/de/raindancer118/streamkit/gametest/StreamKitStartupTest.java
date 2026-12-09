package de.raindancer118.streamkit.gametest;

import com.mojang.brigadier.tree.CommandNode;
import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.compat.ModMenuIntegration;
import de.raindancer118.streamkit.core.Config;
import de.raindancer118.streamkit.mc.SettingsScreen;
import de.raindancer118.streamkit.mc.StatsScreen;
import de.raindancer118.streamkit.zombies.ShotTracker;
import de.raindancer118.streamkit.zombies.ZombiesModule;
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
			for (int n = 0; n < 4; n++) {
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
		}
	}

	private static String get(String url) {
		try (HttpClient http = HttpClient.newHttpClient()) {
			return http.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString()).body();
		} catch (Exception e) {
			throw new AssertionError("GET " + url + " failed", e);
		}
	}
}
