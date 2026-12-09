package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static de.raindancer118.streamkit.zombies.Boards.Line;
import static de.raindancer118.streamkit.zombies.Boards.arr;
import static de.raindancer118.streamkit.zombies.Boards.clock;
import static de.raindancer118.streamkit.zombies.Boards.delta;
import static de.raindancer118.streamkit.zombies.Boards.i;
import static de.raindancer118.streamkit.zombies.Boards.i64;
import static de.raindancer118.streamkit.zombies.Boards.num;
import static de.raindancer118.streamkit.zombies.Boards.obj;
import static de.raindancer118.streamkit.zombies.Boards.pct;
import static de.raindancer118.streamkit.zombies.Boards.str;

/** Everything known about one game, in sections, for the stats screen. Empty sections are left out. */
public final class Details {
	private Details() {
	}

	public static List<Boards.Board> of(JsonObject z) {
		List<Boards.Board> sections = new ArrayList<>();
		add(sections, "§eRounds", rounds(z));
		add(sections, "§eGuns", guns(z));
		add(sections, "§eGold", gold(z));
		add(sections, "§eSurvival", survival(z));
		add(sections, "§eGame", game(z));
		return sections;
	}

	private static List<Line> rounds(JsonObject z) {
		List<Line> lines = new ArrayList<>();
		for (JsonElement e : arr(z, "splits")) {
			JsonObject s = e.getAsJsonObject();
			String gap = s.has("deltaMs") ? " " + delta(i64(s, "deltaMs")) : "";
			lines.add(new Line("r" + i(s, "round"), "§7R" + i(s, "round"),
					"§f" + clock(i64(s, "ms")) + " §8" + clock(i64(s, "cumulativeMs")) + gap));
		}
		return lines;
	}

	private static List<Line> guns(JsonObject z) {
		List<Line> lines = new ArrayList<>();
		for (JsonElement e : arr(obj(z, "accuracy"), "byWeapon")) {
			JsonObject g = e.getAsJsonObject();
			lines.add(new Line("gun:" + str(g, "name", "?"), "§b" + str(g, "name", "?"),
					"§f" + pct(i(g, "hits"), i(g, "shots")) + " §8" + i(g, "hits") + "/" + i(g, "shots")
							+ " §7" + pct(i(g, "headshots"), i(g, "hits")) + " hs"));
		}
		return lines;
	}

	private static List<Line> gold(JsonObject z) {
		JsonObject gold = obj(z, "gold");
		if (gold.isEmpty()) {
			return List.of();
		}
		List<Line> lines = new ArrayList<>();
		lines.add(new Line("earned", "§7Earned", "§6" + num(i(gold, "earned"))));
		for (Map.Entry<String, JsonElement> e : obj(gold, "earnedBy").entrySet()) {
			lines.add(new Line("in:" + e.getKey(), "§8  " + e.getKey(), "§7" + num(e.getValue().getAsLong())));
		}
		lines.add(new Line("spent", "§7Spent", "§6" + num(i(gold, "spent"))));
		for (Map.Entry<String, JsonElement> e : obj(gold, "spentBy").entrySet()) {
			lines.add(new Line("out:" + e.getKey(), "§8  " + e.getKey(), "§7" + num(e.getValue().getAsLong())));
		}
		return lines;
	}

	private static List<Line> survival(JsonObject z) {
		JsonObject s = obj(z, "survival");
		if (s.isEmpty()) {
			return List.of();
		}
		List<Line> lines = new ArrayList<>();
		lines.add(new Line("downs", "§7Downs", "§c" + i(s, "downs")));
		for (Map.Entry<String, JsonElement> e : obj(s, "knockedBy").entrySet()) {
			lines.add(new Line("knocked:" + e.getKey(), "§8  Knocked by " + e.getKey(), "§7" + e.getValue().getAsInt()));
		}
		lines.add(new Line("down", "§7Time down", "§f" + clock(i64(s, "downedMs"))));
		lines.add(new Line("revives", "§7Revives given", "§a" + i(s, "revivesGiven")));
		lines.add(new Line("revived", "§7Revived by others", "§f" + i(s, "revivesReceived")));
		if (s.has("damageTaken")) {
			double damage = s.get("damageTaken").getAsDouble();
			lines.add(new Line("damage", "§7Damage taken", "§f" + (damage == Math.rint(damage) ? String.valueOf((long) damage) : String.valueOf(damage))));
		}
		if (s.has("minHealth")) {
			lines.add(new Line("lowest", "§7Lowest health", "§c" + Math.round(s.get("minHealth").getAsDouble()) + " hp"));
		}
		return lines;
	}

	private static List<Line> game(JsonObject z) {
		List<Line> lines = new ArrayList<>();
		if (z.has("windowsRepaired")) {
			lines.add(new Line("windows", "§7Windows repaired", "§f" + i(z, "windowsRepaired")));
		}
		for (Map.Entry<String, JsonElement> e : obj(z, "powerUps").entrySet()) {
			lines.add(new Line("power:" + e.getKey(), "§7" + e.getKey(), "§f" + e.getValue().getAsInt()));
		}
		int n = 0;
		for (JsonElement e : arr(z, "luckyChest")) {
			JsonObject roll = e.getAsJsonObject();
			lines.add(new Line("chest" + n++, "§7Lucky Chest R" + i(roll, "round"), "§d" + str(roll, "item", "?")));
		}
		n = 0;
		for (JsonElement e : arr(z, "doors")) {
			JsonObject door = e.getAsJsonObject();
			lines.add(new Line("door" + n++, "§7Opened " + str(door, "name", "?"), "§8R" + i(door, "round") + " " + clock(i64(door, "atMs"))));
		}
		return lines;
	}

	private static void add(List<Boards.Board> sections, String title, List<Line> lines) {
		if (!lines.isEmpty()) {
			sections.add(new Boards.Board(title, lines));
		}
	}
}
