package de.raindancer118.streamkit.zombies.map;

import de.raindancer118.streamkit.core.StateHub;

import javax.imageio.ImageIO;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.stream.Stream;

/** All learned maps under {@code maps/}, the one being played, and what the overlay gets of it. */
public final class MapLibrary {
	private final Path dir;
	private final StateHub hub;
	private final Executor io;
	private final BlockTiles tiles;
	private final Map<String, StratMap> loaded = new ConcurrentHashMap<>();
	private volatile StratMap current;

	/** Largest region a PNG is drawn for, in blocks; Zombies maps are far smaller. */
	private static final int MAX_BLOCKS = 512 * 512;

	private volatile List<StratMap.Mate> mates = List.of();

	public MapLibrary(Path dir, StateHub hub, Executor io, BlockTiles tiles) {
		this.dir = dir;
		this.hub = hub;
		this.io = io;
		this.tiles = tiles;
	}

	public void enter(String name) {
		if (current != null && current.name().equals(name)) {
			return;
		}
		leave();
		current = get(name);
	}

	public void leave() {
		StratMap map = current;
		current = null;
		hub.remove("map");
		if (map != null) {
			io.execute(() -> map.save(dir));
		}
	}

	public void saveSoon() {
		StratMap map = current;
		if (map != null) {
			io.execute(() -> map.save(dir));
		}
	}

	public StratMap current() {
		return current;
	}

	public StratMap get(String name) {
		return loaded.computeIfAbsent(name, n -> {
			StratMap map = StratMap.load(dir, n);
			map.windows(KnownWindows.bundled().of(n));
			return map;
		});
	}

	/** Names of every map with something learned, the one being played first. */
	public List<String> known() {
		List<String> names = new ArrayList<>();
		if (current != null) {
			names.add(current.name());
		}
		if (Files.isDirectory(dir)) {
			try (Stream<Path> list = Files.list(dir)) {
				list.filter(Files::isDirectory).map(p -> p.getFileName().toString()).sorted()
						.filter(n -> !names.contains(n)).forEach(names::add);
			} catch (IOException e) {
				// Nothing listed is the same as nothing learned yet.
			}
		}
		loaded.keySet().stream().filter(n -> !names.contains(n) && loaded.get(n).terrain().bounds() != null).forEach(names::add);
		return names;
	}

	/** Puts the current map, cut at the storey the player stands on, into the overlay state. */
	public void publish(int feetY, double x, double z, float yaw) {
		publish(feetY, x, z, yaw, List.of());
	}

	/** Same, with the teammates you can see right now. */
	public void publish(int feetY, double x, double z, float yaw, List<StratMap.Mate> seen) {
		mates = List.copyOf(seen);
		StratMap map = current;
		if (map != null) {
			hub.put("map", map.state(map.floors().nearest(feetY), x, z, yaw, mates));
		}
	}

	/** The teammates last seen, for the map tab. */
	public List<StratMap.Mate> mates() {
		return mates;
	}

	/** PNG of a region of one storey (or of the roofs), or null for a map nobody has played or a region too big. */
	public byte[] png(String name, int floor, boolean roofs, Terrain.Bounds region) {
		return png(name, floor, roofs, region, tiles.size());
	}

	/** Same at {@code px} pixels per block, so the overlay does not pull a full-size picture every few seconds. */
	public byte[] png(String name, int floor, boolean roofs, Terrain.Bounds region, int px) {
		if ((long) region.width() * region.height() > MAX_BLOCKS || region.width() <= 0 || region.height() <= 0) {
			return null;
		}
		StratMap map = current != null && current.name().equals(name) ? current : loaded.get(name);
		if (map == null && Files.isDirectory(dir.resolve(StratMap.folder(name)))) {
			map = get(name);
		}
		if (map == null || map.terrain().bounds() == null) {
			return null;
		}
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(map.image(roofs ? StratMap.ROOFS : StratMap.cut(floor), BlockTiles.scaled(tiles, px), region), "png", out);
			return out.toByteArray();
		} catch (IOException e) {
			return null;
		}
	}
}
