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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Everything learned about one Zombies map, kept across games under {@code maps/<name>/}. */
public final class StratMap {
	/** Markers and spawns this far below or above a storey's feet height still count as on it. */
	private static final int BELOW = 6, ABOVE = 12;
	/** Blocks around the known points that the default view still shows. */
	public static final int PADDING = 6;
	/** A learned spawn this close to a known window is that window. */
	private static final double SAME_SPAWN = 3;

	private final String name;
	private final Terrain terrain = new Terrain();
	private final Floors floors = new Floors();
	private final Markers markers = new Markers();
	private final Spawns spawns = new Spawns();
	private volatile List<KnownWindows.Window> windows = List.of();
	/** Where the player has walked: the playable area, unlike everything else the client has loaded. */
	private int walkedMinX = Integer.MAX_VALUE, walkedMaxX = Integer.MIN_VALUE, walkedMinZ = Integer.MAX_VALUE, walkedMaxZ = Integer.MIN_VALUE;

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

	public List<KnownWindows.Window> windows() {
		return windows;
	}

	public void windows(List<KnownWindows.Window> known) {
		windows = List.copyOf(known);
	}

	public record Room(String name, double x, double y, double z) {
	}

	/** One label per room, in the middle of its windows: those sit in its outer walls. */
	public List<Room> rooms() {
		Map<String, double[]> sums = new LinkedHashMap<>();
		for (KnownWindows.Window w : windows) {
			double[] s = sums.computeIfAbsent(w.room(), k -> new double[4]);
			s[0] += w.x();
			s[1] += w.y();
			s[2] += w.z();
			s[3]++;
		}
		List<Room> rooms = new ArrayList<>();
		sums.forEach((room, s) -> rooms.add(new Room(room, s[0] / s[3], s[1] / s[3], s[2] / s[3])));
		return rooms;
	}

	/** A teammate on your screen right now; nobody else is ever put on the map. */
	public record Mate(String name, double x, double z) {
	}

	/** Windows this far above or below your feet belong to your storey. */
	private static final int SAME_STOREY = 4;
	/** Further than this from every window you are not in any room, say in the lobby. */
	private static final int NO_ROOM = 24;

	/** How far each window's point is moved towards the middle of its room before it counts; see {@link #roomAt}. */
	private static final double INWARD = 10;

	/**
	 * The room you are in: the one owning the nearest window point on your storey. The known points are where
	 * zombies spawn, outside the wall, sometimes right beside a neighbouring room, so each is first moved towards
	 * the middle of its own room, through its window. Against the Dead End remake's repair spots this gets 30 of
	 * 31 right; without the move, standing in the Hotel next to an Alley spawn read as Alley.
	 */
	public String roomAt(double x, double y, double z) {
		Map<String, double[]> middles = new HashMap<>();
		for (Room r : rooms()) {
			middles.put(r.name(), new double[]{r.x(), r.z()});
		}
		String best = null;
		double bestDistance = NO_ROOM;
		for (KnownWindows.Window w : windows) {
			if (Math.abs(w.y() - y) > SAME_STOREY) {
				continue;
			}
			double[] mid = middles.get(w.room());
			double dx = mid[0] - w.x(), dz = mid[1] - w.z(), length = Math.hypot(dx, dz);
			double step = length == 0 ? 0 : Math.min(INWARD, length) / length;
			double d = Math.hypot(w.x() + dx * step - x, w.z() + dz * step - z);
			if (d < bestDistance) {
				best = w.room();
				bestDistance = d;
			}
		}
		return best;
	}

	public synchronized void visit(double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		walkedMinX = Math.min(walkedMinX, bx);
		walkedMaxX = Math.max(walkedMaxX, bx);
		walkedMinZ = Math.min(walkedMinZ, bz);
		walkedMaxZ = Math.max(walkedMaxZ, bz);
	}

	/** Learned spawns, without those that are a known window anyway. */
	public List<Spawns.Spawn> learnedSpawns() {
		List<KnownWindows.Window> known = windows;
		return spawns.points().stream()
				.filter(s -> known.stream().noneMatch(w -> Math.hypot(w.x() - s.x(), w.z() - s.z()) <= SAME_SPAWN))
				.toList();
	}

	/** The height a map for this storey is cut at: two blocks above the feet, under any ceiling. */
	public static int cut(int floor) {
		return floor + 2;
	}

	public boolean onFloor(double y, int floor) {
		int[] band = floors.band(floor);
		return y >= Math.max(band[0], floor - BELOW) && y < Math.min(band[1], floor + ABOVE);
	}

	/**
	 * What to show by default: where you walked, the known windows, and markers and spawns on this storey, with a
	 * little room around, cut to the scanned area. The lobby and anything else loaded around a map stay out.
	 * You only count before anything else is known, so the frame does not follow you around.
	 */
	public synchronized Terrain.Bounds view(int floor, double youX, double youZ) {
		Terrain.Bounds all = terrain.bounds();
		if (all == null) {
			return null;
		}
		int[] box = {walkedMinX, walkedMaxX, walkedMinZ, walkedMaxZ};
		for (Markers.Marker m : markers.all()) {
			if (onFloor(m.y(), floor)) {
				grow(box, m.x(), m.z());
			}
		}
		for (Spawns.Spawn sp : learnedSpawns()) {
			if (onFloor(sp.y(), floor)) {
				grow(box, sp.x(), sp.z());
			}
		}
		for (KnownWindows.Window w : windows) {
			grow(box, w.x(), w.z());
		}
		if (box[0] == Integer.MAX_VALUE) {
			grow(box, youX, youZ);
		}
		return new Terrain.Bounds(Math.max(all.minX(), box[0] - PADDING), Math.max(all.minZ(), box[2] - PADDING),
				Math.min(all.maxX(), box[1] + PADDING), Math.min(all.maxZ(), box[3] + PADDING));
	}

	private static void grow(int[] box, double x, double z) {
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
		box[0] = Math.min(box[0], bx);
		box[1] = Math.max(box[1], bx);
		box[2] = Math.min(box[2], bz);
		box[3] = Math.max(box[3], bz);
	}

	/** A cut above everything: the map as seen from the sky, roofs and all. */
	public static final int ROOFS = Integer.MAX_VALUE / 2;
	/** How map items light a block: a step down, level, a step up; see {@link Terrain#render}. */
	private static final int[] SHADE = {180, 220, 255};

	/**
	 * The region from above, each block as its top texture, shaded like a map item so steps and walls read.
	 * Transparent where nothing was scanned.
	 */
	public BufferedImage image(int cut, BlockTiles tiles, Terrain.Bounds region) {
		int px = tiles.size();
		BufferedImage img = new BufferedImage(region.width() * px, region.height() * px, BufferedImage.TYPE_INT_ARGB);
		int[] ids = terrain.render(cut, region);
		int[] row = new int[px * px];
		for (int i = 0; i < ids.length; i++) {
			int id = ids[i];
			if (id == 0) {
				continue;
			}
			int[] tile = tiles.top(id >> 2);
			if (tile == null) {
				continue;
			}
			int factor = SHADE[Math.min(id & 3, 2)];
			for (int p = 0; p < row.length; p++) {
				int c = tile[p];
				row[p] = (c & 0xFF000000) | ((c >> 16 & 255) * factor / 255) << 16 | ((c >> 8 & 255) * factor / 255) << 8 | (c & 255) * factor / 255;
			}
			img.setRGB((i % region.width()) * px, (i / region.width()) * px, px, px, row, 0, px);
		}
		return img;
	}

	/** What the overlay needs besides the picture: placement, storeys, markers and spawns on this storey, and you. */
	public JsonObject state(int floor, double youX, double youZ, float yaw) {
		return state(floor, youX, youZ, yaw, List.of());
	}

	public JsonObject state(int floor, double youX, double youZ, float yaw, List<Mate> mates) {
		JsonObject o = new JsonObject();
		String here = roomAt(youX, floor, youZ);
		if (here != null) {
			o.addProperty("room", here);
		}
		o.addProperty("name", name);
		o.addProperty("floor", floor);
		o.addProperty("rev", terrain.revision());
		Terrain.Bounds b = terrain.bounds();
		o.addProperty("minX", b == null ? 0 : b.minX());
		o.addProperty("minZ", b == null ? 0 : b.minZ());
		o.addProperty("width", b == null ? 0 : b.width());
		o.addProperty("height", b == null ? 0 : b.height());
		Terrain.Bounds v = view(floor, youX, youZ);
		if (v != null) {
			JsonObject view = new JsonObject();
			view.addProperty("minX", v.minX());
			view.addProperty("minZ", v.minZ());
			view.addProperty("width", v.width());
			view.addProperty("height", v.height());
			o.add("view", view);
		}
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
		for (Spawns.Spawn s : learnedSpawns()) {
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
		JsonArray ws = new JsonArray();
		for (KnownWindows.Window w : windows) {
			if (onFloor(w.y(), floor)) {
				JsonObject j = new JsonObject();
				j.addProperty("room", w.room());
				j.addProperty("n", w.number());
				j.addProperty("x", w.x());
				j.addProperty("z", w.z());
				ws.add(j);
			}
		}
		o.add("windows", ws);
		JsonArray rs = new JsonArray();
		for (Room r : rooms()) {
			if (onFloor(r.y(), floor)) {
				JsonObject j = new JsonObject();
				j.addProperty("name", r.name());
				j.addProperty("x", r.x());
				j.addProperty("z", r.z());
				j.addProperty("here", r.name().equals(here));
				rs.add(j);
			}
		}
		o.add("rooms", rs);
		JsonArray ps = new JsonArray();
		for (Mate m : mates) {
			JsonObject j = new JsonObject();
			j.addProperty("name", m.name());
			j.addProperty("x", m.x());
			j.addProperty("z", m.z());
			ps.add(j);
		}
		o.add("mates", ps);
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
		synchronized (this) {
			if (walkedMinX != Integer.MAX_VALUE) {
				JsonArray walked = new JsonArray();
				walked.add(walkedMinX);
				walked.add(walkedMaxX);
				walked.add(walkedMinZ);
				walked.add(walkedMaxZ);
				o.add("walked", walked);
			}
		}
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
		if (o.has("walked")) {
			JsonArray w = o.getAsJsonArray("walked");
			visit(w.get(0).getAsInt(), w.get(2).getAsInt());
			visit(w.get(1).getAsInt(), w.get(3).getAsInt());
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
