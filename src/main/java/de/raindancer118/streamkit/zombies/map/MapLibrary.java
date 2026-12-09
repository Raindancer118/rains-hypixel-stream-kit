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
import java.util.function.IntUnaryOperator;
import java.util.stream.Stream;

/** All learned maps under {@code maps/}, the one being played, and what the overlay gets of it. */
public final class MapLibrary {
	private final Path dir;
	private final StateHub hub;
	private final Executor io;
	private final IntUnaryOperator argb;
	private final Map<String, StratMap> loaded = new ConcurrentHashMap<>();
	private volatile StratMap current;

	/** {@code argb} turns a packed map colour id into a pixel; Minecraft's own table in game. */
	public MapLibrary(Path dir, StateHub hub, Executor io, IntUnaryOperator argb) {
		this.dir = dir;
		this.hub = hub;
		this.io = io;
		this.argb = argb;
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
		StratMap map = current;
		if (map != null) {
			hub.put("map", map.state(map.floors().nearest(feetY), x, z, yaw));
		}
	}

	/** PNG of one storey, or null for a map nobody has played. */
	public byte[] png(String name, int floor) {
		StratMap map = current != null && current.name().equals(name) ? current : loaded.get(name);
		if (map == null && Files.isDirectory(dir.resolve(StratMap.folder(name)))) {
			map = get(name);
		}
		if (map == null || map.terrain().bounds() == null) {
			return null;
		}
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(map.image(floor, argb), "png", out);
			return out.toByteArray();
		} catch (IOException e) {
			return null;
		}
	}
}
