package de.raindancer118.streamkit.zombies.map;

import de.raindancer118.streamkit.core.Text;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Fixed holograms of a map (machines, shops, doors), grouped by the column they float in. */
public final class Markers {
	public enum Kind { CHEST, MACHINE, POWER, DOOR, SHOP, OTHER }

	/** Lines top to bottom. */
	public record Marker(Kind kind, int x, int y, int z, List<String> lines) {
	}

	record Line(String text, double x, double y, double z) {
	}

	/** Things that float around for a moment: power-ups, revive prompts, countdowns. */
	private static final Set<String> TRANSIENT = Set.of("max ammo", "insta kill", "double gold", "carpenter", "bonus gold",
			"shopping spree", "revive", "revived", "reviving", "knocked down", "hold sneak");

	private final List<List<Line>> groups = new ArrayList<>();
	private int version;

	public synchronized void observe(String raw, double x, double y, double z) {
		String text = Text.plain(raw);
		if (text.isEmpty() || isTransient(text)) {
			return;
		}
		for (List<Line> group : groups) {
			if (!near(group, x, y, z)) {
				continue;
			}
			for (int i = 0; i < group.size(); i++) {
				Line line = group.get(i);
				if (Math.abs(line.y - y) < 0.1) {
					if (!line.text.equals(text)) {
						group.set(i, new Line(text, x, y, z));
						version++;
					}
					return;
				}
			}
			group.add(new Line(text, x, y, z));
			version++;
			return;
		}
		List<Line> group = new ArrayList<>();
		group.add(new Line(text, x, y, z));
		groups.add(group);
		version++;
	}

	public synchronized List<Marker> all() {
		List<Marker> out = new ArrayList<>();
		for (List<Line> group : groups) {
			List<Line> sorted = group.stream().sorted(Comparator.comparingDouble((Line l) -> l.y).reversed()).toList();
			Line low = sorted.getLast();
			List<String> lines = sorted.stream().map(Line::text).toList();
			out.add(new Marker(kind(lines), (int) Math.floor(low.x), (int) Math.floor(low.y), (int) Math.floor(low.z), lines));
		}
		return out;
	}

	/** Changes whenever a marker appears or a line changes. */
	public synchronized int version() {
		return version;
	}

	static Kind kind(List<String> lines) {
		String all = String.join(" ", lines).toLowerCase(Locale.ROOT);
		if (all.contains("lucky chest")) {
			return Kind.CHEST;
		}
		if (all.contains("pack-a-punch") || all.contains("machine") || all.contains("perk")) {
			return Kind.MACHINE;
		}
		if (all.contains("power switch")) {
			return Kind.POWER;
		}
		if (all.contains("door") || all.contains("open area") || all.contains("unlock")) {
			return Kind.DOOR;
		}
		if (all.matches(".*\\d[\\d,]* gold.*")) {
			return Kind.SHOP;
		}
		return Kind.OTHER;
	}

	private static boolean isTransient(String text) {
		String t = text.toLowerCase(Locale.ROOT);
		if (t.matches("[\\d.]+s?")) {
			return true;
		}
		for (String word : TRANSIENT) {
			if (t.contains(word)) {
				return true;
			}
		}
		return false;
	}

	private static boolean near(List<Line> group, double x, double y, double z) {
		for (Line l : group) {
			if (Math.abs(l.x - x) <= 0.6 && Math.abs(l.z - z) <= 0.6 && Math.abs(l.y - y) <= 1.5) {
				return true;
			}
		}
		return false;
	}

	synchronized List<List<Line>> raw() {
		return groups.stream().map(g -> (List<Line>) new ArrayList<>(g)).toList();
	}

	synchronized void load(List<List<Line>> stored) {
		for (List<Line> g : stored) {
			groups.add(new ArrayList<>(g));
		}
	}
}
