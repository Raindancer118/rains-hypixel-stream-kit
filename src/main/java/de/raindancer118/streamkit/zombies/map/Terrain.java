package de.raindancer118.streamkit.zombies.map;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Every scanned column as its solid runs, so any floor can be cut out later without rescanning.
 * Blocks are the game's block state ids (0 is air); a rendered cell is {@code block * 4 + brightness}.
 */
public final class Terrain {
	public record Surface(int block, int height, boolean wall) {
	}

	public record Bounds(int minX, int minZ, int maxX, int maxZ) {
		public int width() {
			return maxX - minX + 1;
		}

		public int height() {
			return maxZ - minZ + 1;
		}
	}

	/** Runs sorted from the top down; each is bottom..top inclusive. */
	private record Column(int[] bottoms, int[] tops, int[] topBlocks, int[] wallBlocks) {
		boolean sameAs(Column o) {
			return Arrays.equals(bottoms, o.bottoms) && Arrays.equals(tops, o.tops)
					&& Arrays.equals(topBlocks, o.topBlocks) && Arrays.equals(wallBlocks, o.wallBlocks);
		}
	}

	/** Block state ids since format 2; format 1 kept map colours. */
	private static final int FORMAT = 0x524B5402;

	private final Map<Long, Column> columns = new HashMap<>();
	private int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
	private int revision;

	public synchronized void put(int x, int z, int[] bottoms, int[] tops, int[] topBlocks, int[] wallBlocks) {
		int n = bottoms.length;
		Integer[] order = new Integer[n];
		for (int i = 0; i < n; i++) {
			order[i] = i;
		}
		Arrays.sort(order, (a, b) -> Integer.compare(tops[b], tops[a]));
		int[] bo = new int[n], to = new int[n], tc = new int[n], wc = new int[n];
		for (int i = 0; i < n; i++) {
			bo[i] = bottoms[order[i]];
			to[i] = tops[order[i]];
			tc[i] = topBlocks[order[i]];
			wc[i] = wallBlocks[order[i]];
		}
		Column column = new Column(bo, to, tc, wc);
		Column old = columns.put(key(x, z), column);
		if (old == null || !old.sameAs(column)) {
			revision++;
		}
		minX = Math.min(minX, x);
		minZ = Math.min(minZ, z);
		maxX = Math.max(maxX, x);
		maxZ = Math.max(maxZ, z);
	}

	/** What a map cut at {@code cut} shows here: the wall the cut passes through, else the highest top below it. */
	public synchronized Surface surface(int x, int z, int cut) {
		Column c = columns.get(key(x, z));
		if (c == null) {
			return null;
		}
		for (int i = 0; i < c.tops.length; i++) {
			if (c.bottoms[i] <= cut && cut <= c.tops[i]) {
				return new Surface(c.wallBlocks[i], cut, true);
			}
			if (c.tops[i] < cut) {
				return new Surface(c.topBlocks[i], c.tops[i], false);
			}
		}
		return null;
	}

	public synchronized Bounds bounds() {
		return columns.isEmpty() ? null : new Bounds(minX, minZ, maxX, maxZ);
	}

	/** Changes whenever a column changes, so callers can keep a rendered image until then. */
	public synchronized int revision() {
		return revision;
	}

	public synchronized int size() {
		return columns.size();
	}

	/**
	 * Packed block ids row by row from the north, 0 where nothing is known. Floors are shaded against their
	 * northern neighbour like a vanilla map (higher bright, lower dark); walls are always bright so a wall of
	 * the floor's own material still shows.
	 */
	public synchronized int[] render(int cut, Bounds b) {
		int w = b.width(), h = b.height();
		int[] ids = new int[w * h];
		for (int dz = 0; dz < h; dz++) {
			for (int dx = 0; dx < w; dx++) {
				Surface s = surface(b.minX() + dx, b.minZ() + dz, cut);
				if (s == null || s.block() == 0) {
					continue;
				}
				Surface north = surface(b.minX() + dx, b.minZ() + dz - 1, cut);
				int shade = 1;
				if (s.wall() || (north != null && north.height() < s.height())) {
					shade = 2;
				} else if (north != null && north.height() > s.height()) {
					shade = 0;
				}
				ids[dz * w + dx] = s.block() * 4 + shade;
			}
		}
		return ids;
	}

	synchronized void write(DataOutputStream out) throws IOException {
		out.writeInt(FORMAT);
		out.writeInt(columns.size());
		for (Map.Entry<Long, Column> e : columns.entrySet()) {
			out.writeLong(e.getKey());
			Column c = e.getValue();
			out.writeShort(c.tops.length);
			for (int i = 0; i < c.tops.length; i++) {
				out.writeShort(c.bottoms[i]);
				out.writeShort(c.tops[i]);
				out.writeInt(c.topBlocks[i]);
				out.writeInt(c.wallBlocks[i]);
			}
		}
	}

	synchronized void read(DataInputStream in) throws IOException {
		if (in.readInt() != FORMAT) {
			// Saved by an older version with map colours instead of blocks: rescanned while playing.
			return;
		}
		int count = in.readInt();
		for (int k = 0; k < count; k++) {
			long key = in.readLong();
			int n = in.readUnsignedShort();
			int[] bo = new int[n], to = new int[n], tc = new int[n], wc = new int[n];
			for (int i = 0; i < n; i++) {
				bo[i] = in.readShort();
				to[i] = in.readShort();
				tc[i] = in.readInt();
				wc[i] = in.readInt();
			}
			put((int) (key >> 32), (int) key, bo, to, tc, wc);
		}
	}

	private static long key(int x, int z) {
		return ((long) x << 32) | (z & 0xFFFFFFFFL);
	}
}
