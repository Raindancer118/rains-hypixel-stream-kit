package de.raindancer118.streamkit.mc;

import com.mojang.blaze3d.platform.NativeImage;
import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.zombies.map.BlockTiles;
import de.raindancer118.streamkit.zombies.map.KnownWindows;
import de.raindancer118.streamkit.zombies.map.Labels;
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
	/** Blocks drawn around the default frame, so you can drag a little past it. */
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
	private double zoom = 1, panX, panZ;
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
			zoom = 1;
			panX = panZ = 0;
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

	void zoom(double delta) {
		zoom = Math.clamp(zoom * (delta > 0 ? 1.25 : 0.8), 1, 8);
	}

	void pan(double dx, double dy) {
		panX += dx;
		panZ += dy;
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
		double scale = Math.min(width / (double) v.width(), mapH / (double) v.height()) * zoom;
		// Whole pixels per block keep textures even, but below 4 rounding down would waste too much of the box.
		if (scale >= 4 && zoom == 1) {
			scale = Math.floor(scale);
		}
		upload(map, f, b, v, scale * Minecraft.getInstance().getWindow().getGuiScale());
		// Place everything by the region the texture was drawn for; the scanned area may have grown since.
		b = texBounds;
		int drawW = (int) Math.round(b.width() * scale), drawH = (int) Math.round(b.height() * scale);
		int x0 = left + (int) ((width - v.width() * scale) / 2 - (v.minX() - b.minX()) * scale + panX);
		int y0 = top + (int) ((mapH - v.height() * scale) / 2 - (v.minZ() - b.minZ()) * scale + panZ);

		g.enableScissor(left, top, left + width, top + mapH);
		g.fill(left, top, left + width, top + mapH, 0x66000000);
		g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x0, y0, 0f, 0f, drawW, drawH, texW, texH, texW, texH);

		Labels labels = new Labels(10);
		for (StratMap.Room r : map.rooms()) {
			if (shown(map, r.y(), f)) {
				int rx = x0 + (int) ((r.x() - b.minX()) * scale), ry = y0 + (int) ((r.z() - b.minZ()) * scale);
				int w = font.width(r.name());
				g.text(font, r.name(), rx - w / 2, labels.place(rx, ry - 4, w + 2), 0xFFFFFFFF, true);
			}
		}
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
		if (player != null && map == mod.maps().current()) {
			you(g, x0 + (int) ((player.getX() - b.minX()) * scale), y0 + (int) ((player.getZ() - b.minZ()) * scale), player.getYRot());
		}
		g.disableScissor();

		g.text(font, LEGEND, left, top + mapH + 4, 0xFFFFFFFF, true);
		if (hover != null) {
			Draw.tooltip(g, hover, mouseX + 10, mouseY - 6);
		}
		return true;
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
	private void upload(StratMap map, int f, Terrain.Bounds all, Terrain.Bounds frame, double screenPxPerBlock) {
		Terrain.Bounds region = region(all, frame);
		int px = 2;
		while (px * 2 <= Math.min(BlockTextures.SIZE, screenPxPerBlock)) {
			px *= 2;
		}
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

	private static Terrain.Bounds region(Terrain.Bounds all, Terrain.Bounds frame) {
		int cx = (frame.minX() + frame.maxX()) / 2, cz = (frame.minZ() + frame.maxZ()) / 2;
		int halfW = Math.min(frame.width() / 2 + MARGIN, MAX_BLOCKS / 2), halfH = Math.min(frame.height() / 2 + MARGIN, MAX_BLOCKS / 2);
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

	/** A small arrow like the map item's player marker: a white tip pointing where you look. */
	private static void you(GuiGraphicsExtractor g, int x, int y, float yaw) {
		dot(g, x, y, 0xFFFFFFFF, 2);
		double rad = Math.toRadians(yaw);
		int tx = x + (int) Math.round(-Math.sin(rad) * 5), ty = y + (int) Math.round(Math.cos(rad) * 5);
		g.fill(tx - 1, ty - 1, tx + 1, ty + 1, 0xFFFFFFFF);
	}
}
