package de.raindancer118.streamkit.zombies.map;

import de.raindancer118.streamkit.core.StateHub;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class MapLibraryTest {
	@TempDir
	Path dir;

	private MapLibrary library(StateHub hub) {
		return new MapLibrary(dir, hub, Runnable::run, StratMapTest.TILES);
	}

	private static void floor(StratMap map) {
		for (int x = 0; x < 6; x++) {
			for (int z = 0; z < 3; z++) {
				map.terrain().put(x, z, new int[]{60}, new int[]{63}, new int[]{1}, new int[]{1});
			}
		}
	}

	@Test
	void enteringAMapPublishesItAndLeavingKeepsWhatWasLearned() {
		StateHub hub = new StateHub();
		MapLibrary maps = library(hub);
		maps.enter("Dead End");
		floor(maps.current());
		maps.current().markers().observe("Lucky Chest", 2.5, 65, 1.5);
		maps.publish(64, 3, 1, 0);
		assertThat(hub.state().getAsJsonObject("map").get("name").getAsString()).isEqualTo("Dead End");
		assertThat(hub.state().getAsJsonObject("map").getAsJsonArray("markers")).hasSize(1);

		maps.leave();
		assertThat(maps.current()).isNull();
		assertThat(hub.state().has("map")).isFalse();

		MapLibrary later = library(new StateHub());
		assertThat(later.get("Dead End").markers().all()).hasSize(1);
		assertThat(later.known()).containsExactly("Dead End");
	}

	@Test
	void thePngIsTheAskedRegionWithBlockTextures() throws Exception {
		MapLibrary maps = library(new StateHub());
		maps.enter("Dead End");
		floor(maps.current());
		BufferedImage img = ImageIO.read(new ByteArrayInputStream(maps.png("Dead End", 64, false, new Terrain.Bounds(0, 0, 5, 2))));
		assertThat(img.getWidth()).isEqualTo(12);
		assertThat(img.getHeight()).isEqualTo(6);
		assertThat(img.getRGB(0, 0) >>> 24).isEqualTo(255);
		assertThat(maps.png("Nowhere", 64, false, new Terrain.Bounds(0, 0, 5, 2))).isNull();
		// A huge region is refused rather than eating the heap.
		assertThat(maps.png("Dead End", 64, false, new Terrain.Bounds(0, 0, 5000, 5000))).isNull();
	}

	@Test
	void theFloorShownIsTheStoreyYouStandOn() {
		StateHub hub = new StateHub();
		MapLibrary maps = library(hub);
		maps.enter("Prison");
		for (int i = 0; i < 40; i++) {
			maps.current().floors().observe(64);
			maps.current().floors().observe(80);
		}
		maps.publish(79, 0, 0, 0);
		assertThat(hub.state().getAsJsonObject("map").get("floor").getAsInt()).isEqualTo(80);
	}
}
