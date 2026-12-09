package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What every surface shows, as Minecraft-formatted lines: sidebar-like boards and the recap as an
 * item tooltip. The HUD, the stats screen, the recap PNG and the browser overlays all draw these, so
 * they cannot drift apart.
 *
 * <p>{@code {game}} and {@code {round}} stand for running clocks; each surface fills them in on its
 * own frame rate with {@link #fill}.
 */
public final class Boards {
	public static final String GAME_CLOCK = "{game}";
	public static final String ROUND_CLOCK = "{round}";
	private static final int BEST_GUN_MIN_SHOTS = 20;

	public record Line(String key, String left, String right) {
		static final Line GAP = new Line("gap", "", "");

		public JsonObject json() {
			JsonObject o = new JsonObject();
			o.addProperty("k", key);
			o.addProperty("l", left);
			o.addProperty("r", right);
			return o;
		}
	}

	public record Board(String title, List<Line> lines) {
		public JsonObject json() {
			JsonObject o = new JsonObject();
			o.addProperty("title", title);
			JsonArray array = new JsonArray();
			lines.forEach(l -> array.add(l.json()));
			o.add("lines", array);
			return o;
		}
	}

	public enum Rarity {
		COMMON('f'), UNCOMMON('a'), RARE('9'), EPIC('5'), LEGENDARY('6'), MYTHIC('d');

		public final char code;

		Rarity(char code) {
			this.code = code;
		}

		public String colour() {
			return "§" + code;
		}
	}

	private Boards() {
	}

	public static Board stats(JsonObject z, Set<String> hidden) {
		JsonObject acc = obj(z, "accuracy");
		JsonObject surv = obj(z, "survival");
		List<Line> lines = new ArrayList<>();
		lines.add(new Line("round", "§7Round", "§c" + (z.get("round").getAsInt() > 0 ? z.get("round").getAsInt() : "-")));
		lines.add(new Line("time", "§7Time", "§f" + gameClock(z)));
		JsonArray splits = arr(z, "splits");
		if (!splits.isEmpty()) {
			JsonObject last = splits.get(splits.size() - 1).getAsJsonObject();
			if (last.has("deltaMs")) {
				lines.add(new Line("split", "§7Last round", delta(last.get("deltaMs").getAsLong())));
			}
		}
		lines.add(Line.GAP);
		lines.add(new Line("accuracy", "§7Accuracy", "§f" + pct(i(acc, "hits"), i(acc, "shots"))));
		lines.add(new Line("headshots", "§7Headshots", "§f" + pct(i(acc, "headshots"), i(acc, "hits"))));
		lines.add(new Line("gold", "§7Gold", "§6" + num(i(obj(z, "gold"), "earned"))));
		lines.add(new Line("downs", "§7Downs", "§c" + i(surv, "downs")));
		lines.add(new Line("revives", "§7Revives", "§a" + i(surv, "revivesGiven")));
		if (z.has("pb")) {
			lines.add(Line.GAP);
			lines.add(new Line("best", "§8Best: Round " + z.getAsJsonObject("pb").get("bestRound").getAsInt(), ""));
		}
		return new Board("§e" + str(z, "map", "Zombies"), tidy(lines, hidden));
	}

	public static Board splits(JsonObject z, int max) {
		List<Line> lines = new ArrayList<>();
		JsonArray splits = arr(z, "splits");
		for (int n = Math.max(0, splits.size() - max); n < splits.size(); n++) {
			JsonObject s = splits.get(n).getAsJsonObject();
			int round = s.get("round").getAsInt();
			String gap = s.has("deltaMs") ? " " + delta(s.get("deltaMs").getAsLong()) : "";
			lines.add(new Line("r" + round, "§7R" + round, "§f" + clock(s.get("ms").getAsLong()) + gap));
		}
		if (!bool(z, "ended") && z.get("round").getAsInt() > 0) {
			lines.add(new Line("now", "§eR" + z.get("round").getAsInt(), "§e" + ROUND_CLOCK));
		}
		lines.add(Line.GAP);
		lines.add(new Line("total", "§7Total", "§f" + gameClock(z)));
		if (z.has("pb")) {
			lines.add(new Line("best", "§8Best: Round " + z.getAsJsonObject("pb").get("bestRound").getAsInt(), ""));
		}
		return new Board("§e" + str(z, "map", "Zombies") + " §7" + str(z, "difficulty", ""), tidy(lines, Set.of()));
	}

	public static Board weapons(JsonObject z) {
		List<JsonObject> guns = guns(z);
		guns.sort(Comparator.comparingInt((JsonObject g) -> i(g, "shots")).reversed());
		List<Line> lines = new ArrayList<>();
		for (int n = 0; n < guns.size(); n++) {
			JsonObject g = guns.get(n);
			lines.add(new Line("gun" + n, "§b" + str(g, "name", "?"),
					"§f" + pct(i(g, "hits"), i(g, "shots")) + " §8" + pct(i(g, "headshots"), i(g, "hits")) + " hs"));
		}
		if (lines.isEmpty()) {
			lines.add(new Line("none", "§7No shots yet", ""));
		}
		return new Board("§eGuns", lines);
	}

	public static Board session(JsonObject s) {
		List<Line> lines = new ArrayList<>();
		lines.add(new Line("games", "§7Games", "§f" + i(s, "games")));
		if (i(s, "bestRound") > 0) {
			lines.add(new Line("best", "§7Best", "§cR" + i(s, "bestRound") + " §8" + str(s, "bestMap", "")));
		}
		lines.add(Line.GAP);
		lines.add(new Line("accuracy", "§7Accuracy", "§f" + pct(i(s, "hits"), i(s, "shots"))));
		lines.add(new Line("headshots", "§7Headshots", "§f" + pct(i(s, "headshots"), i(s, "hits"))));
		lines.add(new Line("gold", "§7Gold", "§6" + num(i(s, "gold"))));
		lines.add(new Line("revives", "§7Revives", "§a" + i(s, "revives")));
		lines.add(new Line("downs", "§7Downs", "§c" + i(s, "downs")));
		lines.add(new Line("clips", "§7Clips", "§f" + i(s, "clips")));
		return new Board("§eTonight", tidy(lines, Set.of()));
	}

	/** The finished game as an item tooltip: name in its rarity colour, stats as lore, rarity last. */
	public static List<String> tooltip(JsonObject z) {
		Rarity rarity = rarity(z);
		JsonObject acc = obj(z, "accuracy");
		JsonObject surv = obj(z, "survival");
		List<String> lines = new ArrayList<>();
		lines.add(rarity.colour() + str(z, "map", "Zombies") + " Run");
		lines.add("§8" + str(z, "difficulty", "Normal") + " · " + (bool(z, "won") ? "Won" : "Round " + z.get("round").getAsInt())
				+ " · " + clockShort(i64(z, "elapsedMs")));
		lines.add("");
		lines.add("§7Accuracy: §a" + pct(i(acc, "hits"), i(acc, "shots")));
		lines.add("§7Headshots: §a" + pct(i(acc, "headshots"), i(acc, "hits")));
		lines.add("§7Gold earned: §6" + num(i(obj(z, "gold"), "earned")));
		lines.add("§7Downs: §c" + i(surv, "downs") + " §7Revives: §a" + i(surv, "revivesGiven"));

		List<String> extra = new ArrayList<>();
		guns(z).stream()
				.filter(g -> i(g, "shots") >= BEST_GUN_MIN_SHOTS)
				.max(Comparator.comparingDouble(g -> (double) i(g, "hits") / i(g, "shots")))
				.ifPresent(g -> extra.add("§7Best gun: §b" + str(g, "name", "?") + " §8(" + pct(i(g, "hits"), i(g, "shots")) + ")"));
		JsonObject slowest = null;
		for (JsonElement e : arr(z, "splits")) {
			if (slowest == null || i64(e.getAsJsonObject(), "ms") > i64(slowest, "ms")) {
				slowest = e.getAsJsonObject();
			}
		}
		if (slowest != null) {
			extra.add("§7Slowest round: §fR" + i(slowest, "round") + " §8" + clock(i64(slowest, "ms")));
		}
		JsonArray chest = arr(z, "luckyChest");
		if (!chest.isEmpty()) {
			extra.add("§7Lucky Chest: §d" + str(chest.get(chest.size() - 1).getAsJsonObject(), "item", "?"));
		}
		if (!extra.isEmpty()) {
			lines.add("");
			lines.addAll(extra);
		}
		if (bool(z, "newBest")) {
			lines.add("");
			lines.add("§eNew personal best");
		}
		lines.add("");
		lines.add(rarity.colour() + "§l" + rarity.name() + " RUN");
		return lines;
	}

	/** How far the run got, against the map's last round. A win is legendary, a win on RIP mythic. */
	public static Rarity rarity(JsonObject z) {
		if (bool(z, "won")) {
			return "RIP".equalsIgnoreCase(str(z, "difficulty", "")) ? Rarity.MYTHIC : Rarity.LEGENDARY;
		}
		int last = str(z, "map", "").toLowerCase(Locale.ROOT).contains("alien") ? 105 : 30;
		double reached = (double) z.get("round").getAsInt() / last;
		if (reached >= 0.6) {
			return Rarity.EPIC;
		}
		if (reached >= 0.4) {
			return Rarity.RARE;
		}
		return reached >= 0.25 ? Rarity.UNCOMMON : Rarity.COMMON;
	}

	/** Replaces the clock placeholders with the time at {@code nowEpochMs}. */
	public static String fill(String text, JsonObject z, long nowEpochMs) {
		if (text.indexOf('{') < 0) {
			return text;
		}
		long end = bool(z, "ended") && z.has("endEpochMs") ? z.get("endEpochMs").getAsLong() : nowEpochMs;
		String game = z.has("zeroEpochMs") ? clock(end - z.get("zeroEpochMs").getAsLong()) : "-";
		String round = z.has("roundStartEpochMs") ? clock(end - z.get("roundStartEpochMs").getAsLong()) : "-";
		return text.replace(GAME_CLOCK, game).replace(ROUND_CLOCK, round);
	}

	public static String strip(String text) {
		return text.replaceAll("§.", "");
	}

	public static String clock(long ms) {
		if (ms < 0) {
			return "-";
		}
		long s = ms / 1000;
		long h = s / 3600;
		long m = s / 60 % 60;
		if (h > 0) {
			return h + ":" + two(m) + ":" + two(s % 60);
		}
		return m + ":" + two(s % 60) + "." + (ms / 100 % 10);
	}

	public static String clockShort(long ms) {
		String full = clock(ms);
		int dot = full.indexOf('.');
		return dot < 0 ? full : full.substring(0, dot);
	}

	public static String delta(long ms) {
		String sign = ms <= 0 ? "-" : "+";
		long abs = Math.abs(ms);
		String text = abs >= 60_000 ? abs / 60_000 + ":" + two(abs / 1000 % 60) : (abs / 1000) + "." + (abs / 100 % 10);
		return (ms <= 0 ? "§a" : "§c") + sign + text;
	}

	public static String pct(int part, int whole) {
		return whole > 0 ? Math.round(part * 100.0 / whole) + "%" : "-";
	}

	public static String num(long n) {
		return String.format(Locale.ROOT, "%,d", n);
	}

	private static String gameClock(JsonObject z) {
		return bool(z, "ended") ? clock(i64(z, "elapsedMs")) : GAME_CLOCK;
	}

	private static List<Line> tidy(List<Line> lines, Set<String> hidden) {
		List<Line> out = new ArrayList<>();
		for (Line line : lines) {
			if (hidden.contains(line.key())) {
				continue;
			}
			boolean gap = line.key().equals("gap");
			if (gap && (out.isEmpty() || out.getLast().key().equals("gap"))) {
				continue;
			}
			out.add(line);
		}
		while (!out.isEmpty() && out.getLast().key().equals("gap")) {
			out.removeLast();
		}
		return out;
	}

	private static List<JsonObject> guns(JsonObject z) {
		List<JsonObject> guns = new ArrayList<>();
		arr(obj(z, "accuracy"), "byWeapon").forEach(e -> guns.add(e.getAsJsonObject()));
		return guns;
	}

	private static String two(long n) {
		return n < 10 ? "0" + n : String.valueOf(n);
	}

	public static JsonObject obj(JsonObject o, String key) {
		return o != null && o.has(key) && o.get(key).isJsonObject() ? o.getAsJsonObject(key) : new JsonObject();
	}

	public static JsonArray arr(JsonObject o, String key) {
		return o != null && o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
	}

	public static int i(JsonObject o, String key) {
		return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsInt() : 0;
	}

	public static long i64(JsonObject o, String key) {
		return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsLong() : 0;
	}

	public static boolean bool(JsonObject o, String key) {
		return o.has(key) && !o.get(key).isJsonNull() && o.get(key).getAsBoolean();
	}

	public static String str(JsonObject o, String key, String fallback) {
		return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : fallback;
	}
}
