package de.raindancer118.streamkit.zombies.map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.raindancer118.streamkit.core.Files2;

import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Everything learned about one Zombies map, kept across games under {@code maps/<name>/}. */
public final class StratMap {
	/** Markers and spawns this far below or above a storey's feet height still count as on it. */
	private static final int BELOW = 6, ABOVE = 12;

	private final String name;
	private final Terrain terrain = new Terrain();
	private final Floors floors = new Floors();
	private final Markers markers = new Markers();
	private final Spawns spawns = new Spawns();

	public StratMap(String name) {
		this.name = name;
	}

	public String name() {
		return name;
	}

	public Terrain terrain() {
		return terrain;
	}

	public Floors floors() {
		return floors;
	}

	public Markers markers() {
		return markers;
	}

	public Spawns spawns() {
		return spawns;
	}

	/** The height a map for this storey is cut at: two blocks above the feet, under any ceiling. */
	public static int cut(int floor) {
		return floor + 2;
	}

	public boolean onFloor(double y, int floor) {
		int[] band = floors.band(floor);
		return y >= Math.max(band[0], floor - BELOW) && y < Math.min(band[1], floor + ABOVE);
	}

	/** One pixel per block, transparent where nothing was scanned; {@code argb} maps a packed colour id. */
	public BufferedImage image(int floor, IntUnaryOperator argb) {
		Terrain.Bounds b = terrain.bounds();
		if (b == null) {
			return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		}
		int[] ids = terrain.render(cut(floor), b);
		BufferedImage img = new BufferedImage(b.width(), b.height(), BufferedImage.TYPE_INT_ARGB);
		for (int i = 0; i < ids.length; i++) {
			if (ids[i] != 0) {
				img.setRGB(i % b.width(), i / b.width(), argb.applyAsInt(ids[i]));
			}
		}
		return img;
	}

	/** What the overlay needs besides the picture: placement, storeys, markers and spawns on this storey, and you. */
	public JsonObject state(int floor, double youX, double youZ, float yaw) {
		JsonObject o = new JsonObject();
		o.addProperty("name", name);
		o.addProperty("floor", floor);
		o.addProperty("rev", terrain.revision());
		Terrain.Bounds b = terrain.bounds();
		o.addProperty("minX", b == null ? 0 : b.minX());
		o.addProperty("minZ", b == null ? 0 : b.minZ());
		o.addProperty("width", b == null ? 0 : b.width());
		o.addProperty("height", b == null ? 0 : b.height());
		JsonArray levels = new JsonArray();
		floors.levels().forEach(levels::add);
		o.add("floors", levels);
		JsonArray ms = new JsonArray();
		for (Markers.Marker m : markers.all()) {
			if (!onFloor(m.y(), floor)) {
				continue;
			}
			JsonObject j = new JsonObject();
			j.addProperty("kind", m.kind().name().toLowerCase());
			j.addProperty("x", m.x());
			j.addProperty("z", m.z());
			JsonArray lines = new JsonArray();
			m.lines().forEach(lines::add);
			j.add("lines", lines);
			ms.add(j);
		}
		o.add("markers", ms);
		JsonArray ss = new JsonArray();
		for (Spawns.Spawn s : spawns.points()) {
			if (!onFloor(s.y(), floor)) {
				continue;
			}
			JsonObject j = new JsonObject();
			j.addProperty("x", s.x());
			j.addProperty("z", s.z());
			j.addProperty("n", s.count());
			ss.add(j);
		}
		o.add("spawns", ss);
		JsonObject you = new JsonObject();
		you.addProperty("x", youX);
		you.addProperty("z", youZ);
		you.addProperty("yaw", yaw);
		o.add("you", you);
		return o;
	}

	public void save(Path mapsDir) {
		Path dir = mapsDir.resolve(folder(name));
		try {
			Files.createDirectories(dir);
			Path tmp = dir.resolve("terrain.bin.gz.tmp");
			try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp))))) {
				terrain.write(out);
			}
			Files.move(tmp, dir.resolve("terrain.bin.gz"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			Files2.writeAtomically(dir.resolve("learned.json"), learned().toString());
		} catch (IOException e) {
			// Losing one save only costs a rescan next game.
		}
	}

	public static StratMap load(Path mapsDir, String name) {
		StratMap map = new StratMap(name);
		Path dir = mapsDir.resolve(folder(name));
		Path terrainFile = dir.resolve("terrain.bin.gz");
		if (Files.exists(terrainFile)) {
			try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(terrainFile))))) {
				map.terrain.read(in);
			} catch (IOException e) {
				// Broken file: the terrain is rescanned while playing.
			}
		}
		Path learnedFile = dir.resolve("learned.json");
		if (Files.exists(learnedFile)) {
			try {
				map.restore(JsonParser.parseString(Files.readString(learnedFile)).getAsJsonObject());
			} catch (IOException | RuntimeException e) {
				// Same: start learning again rather than break the game.
			}
		}
		return map;
	}

	private JsonObject learned() {
		JsonObject o = new JsonObject();
		JsonObject fl = new JsonObject();
		floors.counts().forEach((y, n) -> fl.addProperty(String.valueOf(y), n));
		o.add("floors", fl);
		JsonArray groups = new JsonArray();
		for (List<Markers.Line> g : markers.raw()) {
			JsonArray lines = new JsonArray();
			for (Markers.Line l : g) {
				JsonObject j = new JsonObject();
				j.addProperty("t", l.text());
				j.addProperty("x", l.x());
				j.addProperty("y", l.y());
				j.addProperty("z", l.z());
				lines.add(j);
			}
			groups.add(lines);
		}
		o.add("markers", groups);
		JsonArray cells = new JsonArray();
		spawns.cells().forEach((key, c) -> {
			JsonObject j = new JsonObject();
			j.addProperty("k", key);
			j.addProperty("n", c.n);
			j.addProperty("x", c.sx);
			j.addProperty("y", c.sy);
			j.addProperty("z", c.sz);
			cells.add(j);
		});
		o.add("spawns", cells);
		return o;
	}

	private void restore(JsonObject o) {
		if (o.has("floors")) {
			Map<Integer, Integer> counts = new HashMap<>();
			o.getAsJsonObject("floors").entrySet().forEach(e -> counts.put(Integer.parseInt(e.getKey()), e.getValue().getAsInt()));
			floors.load(counts);
		}
		if (o.has("markers")) {
			List<List<Markers.Line>> groups = new ArrayList<>();
			for (JsonElement g : o.getAsJsonArray("markers")) {
				List<Markers.Line> lines = new ArrayList<>();
				for (JsonElement e : g.getAsJsonArray()) {
					JsonObject j = e.getAsJsonObject();
					lines.add(new Markers.Line(j.get("t").getAsString(), j.get("x").getAsDouble(), j.get("y").getAsDouble(), j.get("z").getAsDouble()));
				}
				if (!lines.isEmpty()) {
					groups.add(lines);
				}
			}
			markers.load(groups);
		}
		if (o.has("spawns")) {
			Map<Long, Spawns.Cell> cells = new HashMap<>();
			for (JsonElement e : o.getAsJsonArray("spawns")) {
				JsonObject j = e.getAsJsonObject();
				Spawns.Cell c = new Spawns.Cell();
				c.n = j.get("n").getAsInt();
				c.sx = j.get("x").getAsDouble();
				c.sy = j.get("y").getAsDouble();
				c.sz = j.get("z").getAsDouble();
				cells.put(j.get("k").getAsLong(), c);
			}
			spawns.load(cells);
		}
	}

	/** Map names are Hypixel's ("Bad Blood"); keep them readable on disk but safe on every OS. */
	static String folder(String name) {
		String safe = name.replaceAll("[^A-Za-z0-9 _-]", "").trim();
		return safe.isEmpty() ? "unknown" : safe;
	}
}
