package de.raindancer118.streamkit.mc;

import com.mojang.blaze3d.platform.NativeImage;
import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.zombies.map.BlockTiles;
import de.raindancer118.streamkit.zombies.map.KnownWindows;
import de.raindancer118.streamkit.zombies.map.Callouts;
import de.raindancer118.streamkit.zombies.map.Markers;
import de.raindancer118.streamkit.zombies.map.Spawns;
import de.raindancer118.streamkit.zombies.map.StratMap;
import de.raindancer118.streamkit.zombies.map.Terrain;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The strat map tab: one storey of a learned map, drawn like a map item, with its markers, spawns and you. */
final class MapView {
	private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(StreamKit.MOD_ID, "strat_map");
	private static final long REDRAW_MS = 2000;
	/** Blocks drawn around the view, so dragging a little does not redraw. */
	private static final int MARGIN = 32;
	/** Largest side of the texture in pixels; bigger regions get fewer pixels per block. */
	private static final int MAX_PIXELS = 2560;
	private static final int MAX_BLOCKS = 256;
	private static final Map<Markers.Kind, String> CODES = Map.of(
			Markers.Kind.CHEST, "§6", Markers.Kind.MACHINE, "§d", Markers.Kind.POWER, "§e",
			Markers.Kind.DOOR, "§7", Markers.Kind.SHOP, "§b", Markers.Kind.OTHER, "§f");
	private static final Map<Markers.Kind, Integer> COLOURS = Map.of(
			Markers.Kind.CHEST, 0xFFFFAA00, Markers.Kind.MACHINE, 0xFFFF55FF, Markers.Kind.POWER, 0xFFFFFF55,
			Markers.Kind.DOOR, 0xFFAAAAAA, Markers.Kind.SHOP, 0xFF55FFFF, Markers.Kind.OTHER, 0xFFFFFFFF);
	private static final String LEGEND = "§6■ §7Chest  §d■ §7Machine  §b■ §7Shop  §7■ Door  §c■ §7Window  §f▲ §7You";

	private final StreamKit mod;
	private String mapName;
	private Integer floor;
	private DynamicTexture texture;
	private String drawnKey;
	private long drawnAt;
	private int texW, texH;
	private static final double MAX_ZOOM = 16;
	private static final int LINE = 10;
	private double zoom = 1;
	/** The block in the middle of the box once you zoomed or dragged; null follows the default frame. */
	private Double centreX, centreZ;
	/** Where the last frame put things, for zooming at the mouse. */
	private double lastScale, lastCentreX, lastCentreZ, boxMidX, boxMidY;
	private String drawnBase;
	private Terrain.Bounds framed;
	private Terrain.Bounds texBounds;
	private final BlockTextures textures;
	private boolean roofs;
	private String framedKey;
	private long framedAt;

	MapView(StreamKit mod, BlockTextures textures) {
		this.mod = mod;
		this.textures = textures;
	}

	boolean roofs() {
		return roofs;
	}

	/** Roofs on is the view from the sky; off cuts the map open above your storey. */
	void toggleRoofs() {
		roofs = !roofs;
	}

	/** The map being played, else the one from the last game, else any learned one. */
	StratMap map() {
		List<String> known = mod.maps().known();
		if (mapName == null || !known.contains(mapName)) {
			StratMap current = mod.maps().current();
			String last = mod.zombies().lastGame() != null && mod.zombies().lastGame().has("map") ? mod.zombies().lastGame().get("map").getAsString() : null;
			mapName = current != null ? current.name() : known.contains(last) ? last : known.isEmpty() ? null : known.getFirst();
			floor = null;
		}
		return mapName == null ? null : mod.maps().get(mapName);
	}

	String mapLabel() {
		return mapName == null ? "No map" : mapName;
	}

	String floorLabel(StratMap map) {
		List<Integer> levels = map.floors().levels();
		int f = floor(map);
		int i = levels.indexOf(f);
		return levels.size() <= 1 ? "Floor 1" : "Floor " + (i + 1) + " of " + levels.size();
	}

	void nextMap() {
		List<String> known = mod.maps().known();
		if (!known.isEmpty()) {
			mapName = known.get((known.indexOf(mapName) + 1) % known.size());
			floor = null;
			resetView();
		}
	}

	void nextFloor(StratMap map) {
		List<Integer> levels = map.floors().levels();
		if (!levels.isEmpty()) {
			floor = levels.get((levels.indexOf(floor(map)) + 1) % levels.size());
		}
	}

	boolean hasManyMaps() {
		return mod.maps().known().size() > 1;
	}

	/** Follows the storey you stand on until you pick one. */
	int floor(StratMap map) {
		if (floor != null) {
			return floor;
		}
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && map == mod.maps().current()) {
			return map.floors().nearest(player.getBlockY());
		}
		List<Integer> levels = map.floors().levels();
		return levels.isEmpty() ? (player != null ? player.getBlockY() : 64) : levels.getFirst();
	}

	private void resetView() {
		zoom = 1;
		centreX = centreZ = null;
	}

	/** Zooms in or out keeping the block under the mouse where it is. */
	void zoom(double delta, double mouseX, double mouseY) {
		if (lastScale <= 0) {
			return;
		}
		double atX = lastCentreX + (mouseX - boxMidX) / lastScale, atZ = lastCentreZ + (mouseY - boxMidY) / lastScale;
		double next = Math.clamp(zoom * (delta > 0 ? 1.25 : 0.8), 1, MAX_ZOOM);
		if (next <= 1.0001) {
			resetView();
			return;
		}
		double scale = lastScale / zoom * next;
		zoom = next;
		centreX = atX - (mouseX - boxMidX) / scale;
		centreZ = atZ - (mouseY - boxMidY) / scale;
	}

	void pan(double dx, double dy) {
		if (lastScale > 0) {
			centreX = lastCentreX - dx / lastScale;
			centreZ = lastCentreZ - dy / lastScale;
		}
	}

	/** From the sky every storey is in view, so are its rooms and windows. */
	private boolean shown(StratMap map, double y, int f) {
		return roofs || map.onFloor(y, f);
	}

	/** Draws into the box; returns false when there is nothing to draw yet. */
	boolean draw(GuiGraphicsExtractor g, int left, int top, int width, int height, int mouseX, int mouseY) {
		StratMap map = map();
		Terrain.Bounds b = map == null ? null : map.terrain().bounds();
		if (b == null) {
			return false;
		}
		int f = floor(map);
		Terrain.Bounds v = frame(map, f);
		Font font = Draw.font();
		int mapH = height - 14;
		List<StratMap.Room> rooms = map.rooms().stream().filter(r -> shown(map, r.y(), f)).toList();
		// Room names sit in a column on either side, so the map itself stays clear.
		int gutter = rooms.stream().mapToInt(r -> font.width(r.name())).max().orElse(-10) + 10;
		double fit = Math.min((width - 2 * gutter) / (double) v.width(), mapH / (double) v.height());
		// Whole pixels per block keep textures even, but below 4 rounding down would waste too much of the box.
		if (fit >= 4) {
			fit = Math.floor(fit);
		}
		double scale = fit * zoom;
		// Dragging stops at the edge of what was scanned, so the view never runs off into nothing.
		double cx = Math.clamp(centreX != null ? centreX : v.minX() + v.width() / 2.0, b.minX(), b.maxX());
		double cz = Math.clamp(centreZ != null ? centreZ : v.minZ() + v.height() / 2.0, b.minZ(), b.maxZ());
		double midX = left + width / 2.0, midY = top + mapH / 2.0;
		lastScale = scale;
		lastCentreX = cx;
		lastCentreZ = cz;
		boxMidX = midX;
		boxMidY = midY;
		upload(map, f, b, new Terrain.Bounds((int) Math.floor(cx - width / 2.0 / scale), (int) Math.floor(cz - mapH / 2.0 / scale),
				(int) Math.ceil(cx + width / 2.0 / scale), (int) Math.ceil(cz + mapH / 2.0 / scale)), scale * Minecraft.getInstance().getWindow().getGuiScale());
		// Place everything by the region the texture was drawn for; the scanned area may have grown since.
		b = texBounds;
		int drawW = (int) Math.round(b.width() * scale), drawH = (int) Math.round(b.height() * scale);
		int x0 = (int) Math.round(midX - (cx - b.minX()) * scale);
		int y0 = (int) Math.round(midY - (cz - b.minZ()) * scale);

		g.enableScissor(left, top, left + width, top + mapH);
		g.fill(left, top, left + width, top + mapH, 0x66000000);
		g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x0, y0, 0f, 0f, drawW, drawH, texW, texH, texW, texH);

		List<String> hover = null;
		for (KnownWindows.Window w : map.windows()) {
			if (shown(map, w.y(), f)) {
				int wx = x0 + (int) ((w.x() - b.minX()) * scale), wy = y0 + (int) ((w.z() - b.minZ()) * scale);
				dot(g, wx, wy, 0xFFFF5555, 1);
				if (Math.abs(mouseX - wx) <= 3 && Math.abs(mouseY - wy) <= 3) {
					hover = List.of("§cWindow", "§7" + w.room() + " " + w.number());
				}
			}
		}
		for (Spawns.Spawn s : map.learnedSpawns()) {
			if (shown(map, s.y(), f)) {
				int sx = x0 + (int) ((s.x() - b.minX()) * scale), sy = y0 + (int) ((s.z() - b.minZ()) * scale);
				dot(g, sx, sy, 0xFFFF5555, 1);
				if (Math.abs(mouseX - sx) <= 3 && Math.abs(mouseY - sy) <= 3) {
					hover = List.of("§cSpawn", "§7Seen " + s.count() + " zombies appear here");
				}
			}
		}
		for (Markers.Marker m : map.markers().all()) {
			if (!shown(map, m.y(), f)) {
				continue;
			}
			int mx = x0 + (int) ((m.x() + 0.5 - b.minX()) * scale), my = y0 + (int) ((m.z() + 0.5 - b.minZ()) * scale);
			String code = CODES.get(m.kind());
			dot(g, mx, my, COLOURS.get(m.kind()), 2);
			if (Math.abs(mouseX - mx) <= 3 && Math.abs(mouseY - my) <= 3) {
				List<String> lines = new ArrayList<>();
				for (int i = 0; i < m.lines().size(); i++) {
					lines.add((i == 0 ? code : "§7") + m.lines().get(i));
				}
				hover = lines;
			}
		}
		LocalPlayer player = Minecraft.getInstance().player;
		boolean live = player != null && map == mod.maps().current();
		callouts(g, font, rooms, live ? map.roomAt(player.getX(), player.getY(), player.getZ()) : null, b, x0, y0, scale, left, top, width, mapH, gutter);
		if (live) {
			for (StratMap.Mate m : mod.maps().mates()) {
				int px = x0 + (int) ((m.x() - b.minX()) * scale), py = y0 + (int) ((m.z() - b.minZ()) * scale);
				dot(g, px, py, 0xFF55FF55, 2);
				if (Math.abs(mouseX - px) <= 3 && Math.abs(mouseY - py) <= 3) {
					hover = List.of("§a" + m.name(), "§7On your screen");
				}
			}
		}
		if (live) {
			you(g, x0 + (int) ((player.getX() - b.minX()) * scale), y0 + (int) ((player.getZ() - b.minZ()) * scale), player.getYRot());
		}
		g.disableScissor();

		g.text(font, LEGEND, left, top + mapH + 4, 0xFFFFFFFF, true);
		if (hover != null) {
			Draw.tooltip(g, hover, mouseX + 10, mouseY - 6);
		}
		return true;
	}

	/**
	 * Each room's name in the column on its side of the box, with a line to a dot in the room. Rooms scrolled out
	 * of view lose their name; names crowding a column stack in the order of their rooms, so lines do not cross.
	 */
	private static void callouts(GuiGraphicsExtractor g, Font font, List<StratMap.Room> rooms, String here, Terrain.Bounds b, int x0, int y0, double scale,
			int left, int top, int width, int mapH, int gutter) {
		List<int[]> west = new ArrayList<>(), east = new ArrayList<>();
		List<String> westNames = new ArrayList<>(), eastNames = new ArrayList<>();
		for (StratMap.Room r : rooms) {
			int ax = x0 + (int) ((r.x() - b.minX()) * scale), ay = y0 + (int) ((r.z() - b.minZ()) * scale);
			if (ax < left + gutter || ax > left + width - gutter || ay < top || ay > top + mapH) {
				continue;
			}
			boolean isWest = ax < left + width / 2;
			(isWest ? west : east).add(new int[]{ax, ay});
			(isWest ? westNames : eastNames).add(r.name());
		}
		for (int side = 0; side < 2; side++) {
			List<int[]> anchors = side == 0 ? west : east;
			List<String> names = side == 0 ? westNames : eastNames;
			if (anchors.isEmpty()) {
				continue;
			}
			int[] ys = Callouts.stack(anchors.stream().mapToInt(a -> a[1]).toArray(), LINE, top + 2, top + mapH - 2);
			int edge = side == 0 ? left + gutter - 3 : left + width - gutter + 3;
			g.fill(side == 0 ? left : edge, top, side == 0 ? edge : left + width, top + mapH, 0x88000000);
			for (int i = 0; i < anchors.size(); i++) {
				int[] a = anchors.get(i);
				int ly = ys[i] + 4;
				line(g, edge, ly, a[0], a[1], 0xFF000000, 1);
				// The room you stand in is picked out in yellow.
				int colour = names.get(i).equals(here) ? 0xFFFFFF55 : 0xFFE0E0E0;
				line(g, edge, ly, a[0], a[1], colour, 0);
				dot(g, a[0], a[1], colour | 0xFF000000, 1);
				int w = font.width(names.get(i));
				g.text(font, names.get(i), side == 0 ? edge - 3 - w : edge + 3, ys[i], names.get(i).equals(here) ? 0xFFFFFF55 : 0xFFFFFFFF, true);
			}
		}
	}

	/** A one-pixel line, stepped like a map item would draw it; {@code shadow} shifts it a pixel down-right. */
	private static void line(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int argb, int shadow) {
		int dx = Math.abs(x2 - x1), dy = -Math.abs(y2 - y1), sx = x1 < x2 ? 1 : -1, sy = y1 < y2 ? 1 : -1, err = dx + dy;
		int x = x1, y = y1;
		while (true) {
			g.fill(x + shadow, y + shadow, x + shadow + 1, y + shadow + 1, argb);
			if (x == x2 && y == y2) {
				return;
			}
			int e2 = 2 * err;
			if (e2 >= dy) {
				err += dy;
				x += sx;
			}
			if (e2 <= dx) {
				err += dx;
				y += sy;
			}
		}
	}

	/** The default frame, held still for a few seconds so it does not wobble as you walk. */
	private Terrain.Bounds frame(StratMap map, int f) {
		String key = map.name() + "|" + f;
		long now = System.currentTimeMillis();
		if (framed == null || !key.equals(framedKey) || now - framedAt > 5000) {
			LocalPlayer player = Minecraft.getInstance().player;
			boolean here = player != null && map == mod.maps().current();
			Terrain.Bounds b = map.terrain().bounds();
			framed = map.view(f, here ? player.getX() : (b.minX() + b.maxX()) / 2.0, here ? player.getZ() : (b.minZ() + b.maxZ()) / 2.0);
			framedKey = key;
			framedAt = now;
		}
		return framed;
	}

	/**
	 * Re-renders the texture for the frame plus a margin when the storey, roofs or region changed, and for new
	 * terrain at most every two seconds. Textures get as many pixels per block as the screen shows, never more:
	 * drawn smaller with nearest sampling they shimmer and tear along the quad's diagonal.
	 */
	private void upload(StratMap map, int f, Terrain.Bounds all, Terrain.Bounds visible, double screenPxPerBlock) {
		int want = 2;
		while (want * 2 <= Math.min(BlockTextures.SIZE, screenPxPerBlock)) {
			want *= 2;
		}
		String base = map.name() + "|" + f + "|" + roofs + "|" + want;
		Terrain.Bounds seen = new Terrain.Bounds(Math.max(all.minX(), visible.minX()), Math.max(all.minZ(), visible.minZ()),
				Math.min(all.maxX(), visible.maxX()), Math.min(all.maxZ(), visible.maxZ()));
		// Dragging and zooming reuse the texture while it still covers the view; only then is a new region drawn.
		Terrain.Bounds region = base.equals(drawnBase) && texBounds != null && covers(texBounds, seen) ? texBounds : region(all, visible);
		drawnBase = base;
		int px = want;
		int side = Math.max(region.width(), region.height());
		while (px > 2 && side * px > MAX_PIXELS) {
			px /= 2;
		}
		String key = map.name() + "|" + f + "|" + roofs + "|" + region + "|" + px;
		long now = System.currentTimeMillis();
		String full = key + "|" + map.terrain().revision();
		if (full.equals(drawnKey) || (drawnKey != null && drawnKey.startsWith(key + "|") && now - drawnAt < REDRAW_MS)) {
			return;
		}
		drawnKey = full;
		drawnAt = now;
		texBounds = region;
		BufferedImage img = map.image(roofs ? StratMap.ROOFS : StratMap.cut(f), BlockTiles.scaled(textures, px), region);
		if (texture == null || texW != img.getWidth() || texH != img.getHeight()) {
			if (texture != null) {
				Minecraft.getInstance().getTextureManager().release(TEXTURE);
			}
			texW = img.getWidth();
			texH = img.getHeight();
			texture = new DynamicTexture(() -> "Strat map", new NativeImage(texW, texH, true));
			Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
		}
		NativeImage pixels = texture.getPixels();
		for (int y = 0; y < texH; y++) {
			for (int x = 0; x < texW; x++) {
				pixels.setPixel(x, y, img.getRGB(x, y));
			}
		}
		texture.upload();
	}

	private static boolean covers(Terrain.Bounds tex, Terrain.Bounds seen) {
		return tex.minX() <= seen.minX() && tex.minZ() <= seen.minZ() && tex.maxX() >= seen.maxX() && tex.maxZ() >= seen.maxZ();
	}

	private static Terrain.Bounds region(Terrain.Bounds all, Terrain.Bounds visible) {
		int cx = (visible.minX() + visible.maxX()) / 2, cz = (visible.minZ() + visible.maxZ()) / 2;
		int halfW = Math.min(visible.width() / 2 + MARGIN, MAX_BLOCKS / 2), halfH = Math.min(visible.height() / 2 + MARGIN, MAX_BLOCKS / 2);
		return new Terrain.Bounds(Math.max(all.minX(), cx - halfW), Math.max(all.minZ(), cz - halfH),
				Math.min(all.maxX(), cx + halfW), Math.min(all.maxZ(), cz + halfH));
	}

	void close() {
		if (texture != null) {
			Minecraft.getInstance().getTextureManager().release(TEXTURE);
			texture = null;
			drawnKey = null;
		}
	}

	private static void dot(GuiGraphicsExtractor g, int x, int y, int argb, int r) {
		g.fill(x - r - 1, y - r - 1, x + r + 1, y + r + 1, 0xFF000000);
		g.fill(x - r, y - r, x + r, y + r, argb);
	}

	/** You, as the map item draws you: a white arrow with a black edge, pointing where you look. */
	private static void you(GuiGraphicsExtractor g, int x, int y, float yaw) {
		arrow(g, x, y, yaw, 7.5, 0xFF000000);
		arrow(g, x, y, yaw, 5.5, 0xFFFFFFFF);
	}

	/** A dart of this size around (x, y), filled pixel by pixel since the GUI has no rotated shapes. */
	private static void arrow(GuiGraphicsExtractor g, int x, int y, float yaw, double size, int argb) {
		double rad = Math.toRadians(yaw), sin = Math.sin(rad), cos = Math.cos(rad);
		int r = (int) Math.ceil(size);
		for (int dy = -r; dy <= r; dy++) {
			for (int dx = -r; dx <= r; dx++) {
				// Into the arrow's own frame: v runs from its tail to its tip, u across.
				double v = -dx * sin + dy * cos, u = dx * cos + dy * sin;
				if (v <= size && v >= -size * 0.8 && Math.abs(u) <= (size - v) * 0.6 && !(v < -size * 0.2 && Math.abs(u) < (-v - size * 0.2) * 1.2)) {
					g.fill(x + dx, y + dy, x + dx + 1, y + dy + 1, argb);
				}
			}
		}
	}
}
