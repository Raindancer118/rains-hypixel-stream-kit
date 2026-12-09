package de.raindancer118.streamkit.zombies.map;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StratMapTest {
	private static final int STONE = 11;
	private static final int WOOD = 13;
	private static final int GRASS = 1;

	@TempDir
	Path dir;

	/** Floor of grass at y=63, a stone wall at x=5 up to y=66, a wooden roof over x≥5 at y=70. */
	private static void room(Terrain t) {
		for (int x = 0; x < 10; x++) {
			for (int z = 0; z < 4; z++) {
				if (x == 5) {
					t.put(x, z, new int[]{60}, new int[]{70}, new int[]{WOOD}, new int[]{STONE});
				} else if (x > 5) {
					t.put(x, z, new int[]{70, 60}, new int[]{70, 63}, new int[]{WOOD, GRASS}, new int[]{WOOD, GRASS});
				} else {
					t.put(x, z, new int[]{60}, new int[]{63}, new int[]{GRASS}, new int[]{GRASS});
				}
			}
		}
	}

	@Test
	void theCutLooksUnderTheRoofAndShowsWallsAsTheirBase() {
		Terrain t = new Terrain();
		room(t);
		// Standing on the floor at y=64, the cut is y=66: the roof is gone, the floor shows, the wall is stone.
		assertThat(t.surface(7, 1, 66).colour()).isEqualTo(GRASS);
		assertThat(t.surface(7, 1, 66).height()).isEqualTo(63);
		assertThat(t.surface(5, 1, 66).colour()).isEqualTo(STONE);
		assertThat(t.surface(5, 1, 66).wall()).isTrue();
		// From above everything, the roof is what you see.
		assertThat(t.surface(7, 1, 200).colour()).isEqualTo(WOOD);
		assertThat(t.surface(50, 50, 66)).isNull();
	}

	@Test
	void shadingFollowsTheNorthNeighbourLikeAVanillaMap() {
		Terrain t = new Terrain();
		room(t);
		int[] ids = t.render(66, t.bounds());
		Terrain.Bounds b = t.bounds();
		int w = b.width();
		// Walls are always lit bright, so one of floor material still stands out.
		assertThat(ids[1 * w + 5]).isEqualTo(STONE * 4 + 2);
		// Floor next to floor: NORMAL.
		assertThat(ids[1 * w + 2]).isEqualTo(GRASS * 4 + 1);
		// The northern edge has no neighbour: NORMAL too.
		assertThat(ids[2]).isEqualTo(GRASS * 4 + 1);
	}

	@Test
	void aWallStandingSouthOfAFloorIsLitBright() {
		Terrain t = new Terrain();
		t.put(0, 0, new int[]{60}, new int[]{63}, new int[]{GRASS}, new int[]{GRASS});
		t.put(0, 1, new int[]{60}, new int[]{70}, new int[]{WOOD}, new int[]{STONE});
		t.put(0, 2, new int[]{60}, new int[]{63}, new int[]{GRASS}, new int[]{GRASS});
		int[] ids = t.render(66, t.bounds());
		assertThat(ids[1]).isEqualTo(STONE * 4 + 2);
		assertThat(ids[2]).isEqualTo(GRASS * 4);
	}

	@Test
	void floorsComeFromWhereThePlayerSpendsTime() {
		Floors floors = new Floors();
		for (int i = 0; i < 300; i++) {
			floors.observe(64);
		}
		for (int i = 0; i < 120; i++) {
			floors.observe(72);
		}
		for (int i = 0; i < 100; i++) {
			floors.observe(73);
		}
		floors.observe(90);
		assertThat(floors.levels()).containsExactly(64, 72);
		assertThat(floors.nearest(71)).isEqualTo(72);
		assertThat(floors.band(64)).isEqualTo(new int[]{Integer.MIN_VALUE, 70});
		assertThat(floors.band(72)).isEqualTo(new int[]{70, Integer.MAX_VALUE});
	}

	@Test
	void hologramLinesBecomeOneMarkerWithAKind() {
		Markers markers = new Markers();
		markers.observe("§bShotgun", 10.5, 66.8, 4.5);
		markers.observe("§6900 Gold", 10.5, 66.5, 4.5);
		markers.observe("§dLucky Chest", 30.5, 65.0, 2.5);
		markers.observe("§6§lPack-a-Punch", 40.5, 66.0, 9.5);
		markers.observe("§eMAX AMMO", 12.0, 65.0, 12.0);
		markers.observe("§cREVIVE", 14.0, 65.0, 14.0);

		List<Markers.Marker> all = markers.all();
		assertThat(all).hasSize(3);
		Markers.Marker shop = all.stream().filter(m -> m.kind() == Markers.Kind.SHOP).findFirst().orElseThrow();
		assertThat(shop.lines()).containsExactly("Shotgun", "900 Gold");
		assertThat(shop.x()).isEqualTo(10);
		assertThat(all).anyMatch(m -> m.kind() == Markers.Kind.CHEST);
		assertThat(all).anyMatch(m -> m.kind() == Markers.Kind.MACHINE && m.lines().getFirst().equals("Pack-a-Punch"));
	}

	@Test
	void seeingAHologramAgainAddsNothing() {
		Markers markers = new Markers();
		for (int i = 0; i < 5; i++) {
			markers.observe("Lucky Chest", 30.5, 65, 2.5);
		}
		assertThat(markers.all()).hasSize(1);
		assertThat(markers.version()).isEqualTo(1);
	}

	@Test
	void spawnsAreWhereZombiesKeepAppearingAndNotTheStragglers() {
		Spawns spawns = new Spawns();
		for (int i = 0; i < 20; i++) {
			spawns.observe(10 + (i % 2), 64, 20);
			spawns.observe(-30, 64, 5 + (i % 3) * 0.4);
		}
		// Stragglers that walked in from somewhere, one each.
		for (int i = 0; i < 15; i++) {
			spawns.observe(i * 7, 64, -40);
		}
		List<Spawns.Spawn> points = spawns.points();
		assertThat(points).hasSize(2);
		assertThat(points).anyMatch(p -> Math.abs(p.x() - 11) <= 1 && Math.abs(p.z() - 20) <= 1);
		assertThat(points).anyMatch(p -> Math.abs(p.x() + 30) <= 1 && Math.abs(p.z() - 5) <= 1);
	}

	@Test
	void aMapIsKeptPerNameAndComesBackAfterARestart() {
		StratMap map = new StratMap("Bad Blood");
		room(map.terrain());
		for (int i = 0; i < 50; i++) {
			map.floors().observe(64);
			map.spawns().observe(8, 64, 2);
		}
		map.markers().observe("Lucky Chest", 2.5, 65, 2.5);
		map.save(dir);

		StratMap back = StratMap.load(dir, "Bad Blood");
		assertThat(back.terrain().surface(7, 1, 66).colour()).isEqualTo(GRASS);
		assertThat(back.floors().levels()).containsExactly(64);
		assertThat(back.markers().all()).hasSize(1);
		assertThat(back.spawns().points()).hasSize(1);
		assertThat(StratMap.load(dir, "Prison").terrain().bounds()).isNull();
	}

	@Test
	void theStateForTheOverlayHasTheFloorItsMarkersAndYou() {
		StratMap map = new StratMap("Dead End");
		room(map.terrain());
		for (int i = 0; i < 50; i++) {
			map.floors().observe(64);
			map.spawns().observe(8, 64, 2);
		}
		map.markers().observe("Lucky Chest", 2.5, 65, 2.5);
		map.markers().observe("Ultimate Machine", 3.5, 90, 2.5);

		JsonObject state = map.state(64, 7.2, 2.9, 90f);
		assertThat(state.get("name").getAsString()).isEqualTo("Dead End");
		assertThat(state.get("floor").getAsInt()).isEqualTo(64);
		assertThat(state.getAsJsonArray("markers")).hasSize(1);
		assertThat(state.getAsJsonArray("spawns")).hasSize(1);
		assertThat(state.getAsJsonObject("you").get("x").getAsDouble()).isEqualTo(7.2);
		assertThat(state.get("width").getAsInt()).isEqualTo(10);
	}

	@Test
	void thePngIsOnePixelPerBlockWithUnknownLeftClear() {
		StratMap map = new StratMap("Dead End");
		room(map.terrain());
		map.terrain().put(20, 0, new int[]{60}, new int[]{63}, new int[]{GRASS}, new int[]{GRASS});
		BufferedImage png = map.image(64, id -> 0xFF000000 | id);
		assertThat(png.getWidth()).isEqualTo(21);
		assertThat(png.getRGB(2, 1)).isEqualTo(0xFF000000 | (GRASS * 4 + 1));
		assertThat(png.getRGB(15, 1) >>> 24).isZero();
	}

	@Test
	void theViewFramesWhatWasLearnedNotTheWholeLoadedWorld() {
		StratMap map = new StratMap("Dead End");
		for (int x = -200; x <= 200; x += 10) {
			map.terrain().put(x, x, new int[]{60}, new int[]{63}, new int[]{GRASS}, new int[]{GRASS});
		}
		assertThat(map.view(64, 0, 0).width()).isEqualTo(2 * StratMap.PADDING + 1);
		map.markers().observe("Lucky Chest", 30.5, 65, 10.5);
		Terrain.Bounds view = map.view(64, 0, 0);
		assertThat(view.minX()).isEqualTo(30 - StratMap.PADDING);
		assertThat(view.maxX()).isEqualTo(30 + StratMap.PADDING);
		// Walking around does not move the frame once something fixed is known.
		assertThat(map.view(64, -150, -150)).isEqualTo(view);
		assertThat(map.state(64, 0, 0, 0).getAsJsonObject("view").get("minX").getAsInt()).isEqualTo(30 - StratMap.PADDING);
		// Never wider than what was scanned.
		assertThat(new StratMap("Empty").view(64, 0, 0)).isNull();
	}

	@Test
	void theKnownWindowsComeWithTheMod() {
		var windows = KnownWindows.bundled();
		assertThat(windows.of("Dead End")).hasSize(30);
		assertThat(windows.of("Bad Blood")).hasSize(31);
		assertThat(windows.of("Alien Arcadium")).hasSize(11);
		assertThat(windows.of("Prison")).isEmpty();
		KnownWindows.Window first = windows.of("Dead End").getFirst();
		assertThat(first.room()).isEqualTo("Alley");
		assertThat(first.x()).isEqualTo(4.5);
		assertThat(first.z()).isEqualTo(43.5);
	}

	@Test
	void knownWindowsShowAsSpawnsAndLearnedOnesNextToThemStepAside() {
		StratMap map = new StratMap("Dead End");
		room(map.terrain());
		map.windows(List.of(new KnownWindows.Window("Alley", 1, 8.5, 64, 2.5)));
		for (int i = 0; i < 20; i++) {
			map.spawns().observe(9, 64, 2);
			map.spawns().observe(1, 64, 1);
		}
		JsonObject state = map.state(64, 0, 0, 0);
		assertThat(state.getAsJsonArray("windows")).hasSize(1);
		assertThat(state.getAsJsonArray("windows").get(0).getAsJsonObject().get("room").getAsString()).isEqualTo("Alley");
		assertThat(state.getAsJsonArray("spawns")).hasSize(1);
		assertThat(state.getAsJsonArray("spawns").get(0).getAsJsonObject().get("x").getAsDouble()).isLessThan(3);
	}

	@Test
	void theViewFitsWhereYouWalkedAndTheWindows(@TempDir Path other) {
		StratMap map = new StratMap("Dead End");
		for (int x = -200; x <= 200; x += 10) {
			map.terrain().put(x, x, new int[]{60}, new int[]{63}, new int[]{GRASS}, new int[]{GRASS});
		}
		map.visit(-10, -5);
		map.visit(10, 5);
		Terrain.Bounds view = map.view(64, 100, 100);
		assertThat(view.minX()).isEqualTo(-10 - StratMap.PADDING);
		assertThat(view.maxZ()).isEqualTo(5 + StratMap.PADDING);
		map.windows(List.of(new KnownWindows.Window("Alley", 1, 40.5, 64, 0.5)));
		assertThat(map.view(64, 0, 0).maxX()).isEqualTo(40 + StratMap.PADDING);
		map.save(other);
		assertThat(StratMap.load(other, "Dead End").view(64, 100, 100).minX()).isEqualTo(-10 - StratMap.PADDING);
	}
}
