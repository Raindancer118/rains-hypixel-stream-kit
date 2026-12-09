package de.raindancer118.streamkit.gametest;

import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.mc.StatsScreen;
import de.raindancer118.streamkit.zombies.map.KnownWindows;
import de.raindancer118.streamkit.zombies.map.StratMap;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Stream;

/**
 * Screenshots the map of a real Zombies world. Off unless {@code RSK_PREVIEW_WORLD} names a world folder (the
 * remakes are not ours to ship); {@code RSK_PREVIEW_MAP} says which map it is, Dead End by default.
 */
public class RealMapPreviewTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		String source = System.getenv("RSK_PREVIEW_WORLD");
		if (source == null || source.isBlank()) {
			return;
		}
		String name = System.getenv().getOrDefault("RSK_PREVIEW_MAP", "Dead End");
		List<KnownWindows.Window> windows = KnownWindows.bundled().of(name);
		StreamKit mod = StreamKit.get();

		TestWorldSave save;
		try (TestSingleplayerContext fresh = context.worldBuilder().create()) {
			save = fresh.getWorldSave();
		}
		for (String dir : List.of("region", "entities")) {
			// 26.x keeps the overworld under dimensions/; older saves have it at the top.
			copy(Path.of(source, dir), save.getSaveDirectory().resolve("dimensions/minecraft/overworld").resolve(dir));
		}
		try (TestSingleplayerContext world = save.open()) {
			world.getServer().runCommand("gamemode creative @a");
			context.runOnClient(client -> mod.maps().enter(name));
			// Walk the rooms as a player would: the known points are where zombies spawn outside the walls, so step
			// a few blocks in towards the middle of the map and stand on the floor found there.
			double cx = windows.stream().mapToDouble(KnownWindows.Window::x).average().orElse(0);
			double cz = windows.stream().mapToDouble(KnownWindows.Window::z).average().orElse(0);
			String start = null;
			for (KnownWindows.Window w : windows) {
				double d = Math.max(1, Math.hypot(cx - w.x(), cz - w.z()));
				int x = (int) Math.floor(w.x() + (cx - w.x()) / d * 6), z = (int) Math.floor(w.z() + (cz - w.z()) / d * 6);
				world.getServer().runCommand("tp @a " + (x + 0.5) + " " + w.y() + " " + (z + 0.5));
				context.waitTicks(5);
				int y = context.computeOnClient(client -> {
					for (int dy = 4; dy >= -8; dy--) {
						BlockPos at = BlockPos.containing(x, w.y() + dy, z);
						if (solid(client.level, at.below()) && !solid(client.level, at) && !solid(client.level, at.above())) {
							return at.getY();
						}
					}
					return (int) w.y();
				});
				String spot = (x + 0.5) + " " + y + " " + (z + 0.5);
				start = start == null ? spot : start;
				world.getServer().runCommand("tp @a " + spot);
				context.waitTicks(20);
			}
			context.waitTicks(400);
			context.runOnClient(client -> {
				StratMap map = mod.maps().current();
				if (map == null || map.terrain().bounds() == null) {
					throw new AssertionError("Nothing scanned on " + name);
				}
			});
			world.getServer().runCommand("tp @a " + start);
			context.waitTicks(20);
			// What OBS would get, kept for a look at the overlay with a real map.
			context.runOnClient(client -> {
				mod.maps().publish(client.player.getBlockY(), client.player.getX(), client.player.getZ(), client.player.getYRot());
				Path dir = client.gameDirectory.toPath().resolve("screenshots");
				try (HttpClient http = HttpClient.newHttpClient()) {
					String state = http.send(HttpRequest.newBuilder(URI.create(mod.overlayUrl() + "api/state")).build(),
							HttpResponse.BodyHandlers.ofString()).body();
					Files.createDirectories(dir);
					Files.writeString(dir.resolve("rsk_real_state.json"), state);
					StratMap map = mod.maps().current();
					int floor = map.floors().nearest(client.player.getBlockY());
					var v = map.view(floor, client.player.getX(), client.player.getZ());
					for (int roofs = 0; roofs <= 1; roofs++) {
						String png = mod.overlayUrl() + "api/map.png?map=" + name.replace(" ", "%20") + "&floor=" + floor + "&roofs=" + roofs
								+ "&x=" + v.minX() + "&z=" + v.minZ() + "&w=" + v.width() + "&h=" + v.height() + "&px=8";
						Files.write(dir.resolve("rsk_real_overlay_" + roofs + ".png"), http.send(HttpRequest.newBuilder(URI.create(png)).build(),
								HttpResponse.BodyHandlers.ofByteArray()).body());
					}
				} catch (IOException | InterruptedException e) {
					throw new AssertionError("Overlay data for the preview failed", e);
				}
			});
			context.setScreen(() -> new StatsScreen(mod, null).show(StatsScreen.Page.MAP));
			context.waitTicks(10);
			context.takeScreenshot("rsk_real_map");
			// Six notches of the wheel a little left of the middle, the way you would zoom in on a room.
			context.runOnClient(client -> {
				var screen = client.gui.screen();
				for (int i = 0; i < 6; i++) {
					screen.mouseScrolled(screen.width / 2.0 - 30, screen.height / 2.0, 0, 1);
				}
			});
			context.waitTicks(10);
			context.takeScreenshot("rsk_real_map_zoomed");
			context.setScreen(() -> new StatsScreen(mod, null).show(StatsScreen.Page.MAP).withNextFloor());
			context.waitTicks(10);
			context.takeScreenshot("rsk_real_map_upstairs");
			context.setScreen(() -> new StatsScreen(mod, null).show(StatsScreen.Page.MAP).withRoofs());
			context.waitTicks(10);
			context.takeScreenshot("rsk_real_map_roofs");
			context.setScreen(() -> null);
			context.runOnClient(client -> mod.maps().leave());
		}
	}

	private static boolean solid(Level level, BlockPos at) {
		return !level.getBlockState(at).getCollisionShape(level, at).isEmpty();
	}

	private static void copy(Path from, Path to) {
		if (!Files.isDirectory(from)) {
			return;
		}
		try (Stream<Path> files = Files.list(from)) {
			Files.createDirectories(to);
			for (Path f : files.toList()) {
				Files.copy(f, to.resolve(f.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
