package de.raindancer118.streamkit.zombies.map;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Storeys of a map, learned from the feet heights the player keeps standing at. */
public final class Floors {
	/** Heights closer than this belong to the same storey (slabs, stairs, small steps). */
	private static final int SAME_STOREY = 3;
	/** You count as upstairs once your feet are this close below the next storey. */
	private static final int STAIRS = 2;

	private final TreeMap<Integer, Integer> counts = new TreeMap<>();

	public synchronized void observe(int feetY) {
		counts.merge(feetY, 1, Integer::sum);
	}

	public synchronized List<Integer> levels() {
		int total = counts.values().stream().mapToInt(Integer::intValue).sum();
		int needed = Math.max(10, total / 20);
		List<Integer> levels = new ArrayList<>();
		int clusterCount = 0, best = 0, bestCount = -1, last = Integer.MIN_VALUE;
		for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
			if (clusterCount > 0 && e.getKey() - last > SAME_STOREY) {
				if (clusterCount >= needed) {
					levels.add(best);
				}
				clusterCount = 0;
				bestCount = -1;
			}
			clusterCount += e.getValue();
			if (e.getValue() > bestCount) {
				best = e.getKey();
				bestCount = e.getValue();
			}
			last = e.getKey();
		}
		if (clusterCount >= needed) {
			levels.add(best);
		}
		return levels;
	}

	/** The storey whose band holds y, or y itself before any storey is known. */
	public synchronized int nearest(int y) {
		List<Integer> levels = levels();
		for (int level : levels) {
			int[] band = band(levels, level);
			if (y >= band[0] && y < band[1]) {
				return level;
			}
		}
		return y;
	}

	/** Heights [from, to) that belong to this storey. */
	public synchronized int[] band(int level) {
		return band(levels(), level);
	}

	private static int[] band(List<Integer> levels, int level) {
		int i = levels.indexOf(level);
		int from = i > 0 ? level - STAIRS : Integer.MIN_VALUE;
		int to = i >= 0 && i + 1 < levels.size() ? levels.get(i + 1) - STAIRS : Integer.MAX_VALUE;
		return new int[]{from, to};
	}

	synchronized Map<Integer, Integer> counts() {
		return new TreeMap<>(counts);
	}

	synchronized void load(Map<Integer, Integer> stored) {
		counts.putAll(stored);
	}
}
