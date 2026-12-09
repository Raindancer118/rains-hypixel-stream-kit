package de.raindancer118.streamkit.zombies.map;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where zombies appear, learned from the first position each hostile mob is seen at. Over a few games the
 * windows and spawn rooms stand out; mobs that walked in from elsewhere stay single and drop out.
 */
public final class Spawns {
	public record Spawn(double x, double y, double z, int count) {
	}

	static final class Cell {
		int n;
		double sx, sy, sz;
	}

	private static final int CELL = 2;
	private static final double MERGE = 3;

	private final Map<Long, Cell> cells = new HashMap<>();

	public synchronized void observe(double x, double y, double z) {
		long key = ((long) Math.floorDiv((int) Math.floor(x), CELL) << 32) | (Math.floorDiv((int) Math.floor(z), CELL) & 0xFFFFFFFFL);
		Cell c = cells.computeIfAbsent(key, k -> new Cell());
		c.n++;
		c.sx += x;
		c.sy += y;
		c.sz += z;
	}

	public synchronized List<Spawn> points() {
		int max = cells.values().stream().mapToInt(c -> c.n).max().orElse(0);
		int needed = Math.max(5, (int) Math.ceil(max * 0.2));
		List<Cell> strong = cells.values().stream().filter(c -> c.n >= needed)
				.sorted(Comparator.comparingInt((Cell c) -> c.n).reversed()).toList();
		List<Cell> merged = new ArrayList<>();
		for (Cell c : strong) {
			Cell into = null;
			for (Cell m : merged) {
				if (Math.hypot(m.sx / m.n - c.sx / c.n, m.sz / m.n - c.sz / c.n) <= MERGE) {
					into = m;
					break;
				}
			}
			if (into == null) {
				into = new Cell();
				merged.add(into);
			}
			into.n += c.n;
			into.sx += c.sx;
			into.sy += c.sy;
			into.sz += c.sz;
		}
		return merged.stream().map(m -> new Spawn(m.sx / m.n, m.sy / m.n, m.sz / m.n, m.n)).toList();
	}

	synchronized Map<Long, Cell> cells() {
		return new HashMap<>(cells);
	}

	synchronized void load(Map<Long, Cell> stored) {
		cells.putAll(stored);
	}
}
