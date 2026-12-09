package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.raindancer118.streamkit.core.Text;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One Zombies game, built only from what Hypixel shows the player: titles, chat, the action bar,
 * the sidebar and our own health. No Minecraft classes, so every rule is unit-tested.
 *
 * <p>The message formats are Hypixel's English ones, as matched by Not Enough Zombies and Zombies
 * Utils. Hypixel set to another language leaves most counters at zero.
 */
public final class ZombiesGame {
	/** What the game asks the clip director for; the director decides whether and when. */
	public interface ClipRequests {
		void clip(String reason, String label, long delayMs);
	}

	private static final Pattern ROUND = Pattern.compile("^Round (\\d+)$");
	private static final Pattern MADE_IT = Pattern.compile("^You made it to Round (\\d+)!$");
	private static final Pattern GOLD = Pattern.compile("^\\+(\\d+) Gold(?: \\((.+)\\))?$");
	private static final Pattern PURCHASE = Pattern.compile("^You purchased (.+)!$");
	private static final Pattern OPENED = Pattern.compile("^([A-Za-z0-9_]{3,16}) opened (.+)!$");
	private static final Pattern MY_LUCKY = Pattern.compile("^You found (.+) in the Lucky Chest!.*$");
	private static final Pattern POWER_UP = Pattern.compile(
			"^([A-Za-z0-9_]{3,16}) activated (Shopping Spree|Double Gold|Max Ammo|Insta Kill|Carpenter|Bonus Gold)(?: for (\\d+)s)?!$");
	private static final Pattern KNOCKED = Pattern.compile(
			"^([A-Za-z0-9_]{3,16}) was knocked down by (.+) in (.+)! You have (\\d+)s to (?:get revived|revive them)!$");
	private static final Pattern REVIVED = Pattern.compile("^([A-Za-z0-9_]{3,16}) revived ([A-Za-z0-9_]{3,16})!$");
	private static final Pattern DIFFICULTY = Pattern.compile("(?:\\b(Normal|Hard|RIP) Difficulty\\b|Difficulty: (Normal|Hard|RIP))");
	private static final String WINDOW_DONE = "You have fully repaired this window!";

	/** How far apart a gold drop on the sidebar and the message that explains it may be. */
	static final long SPEND_MATCH_MS = 2_000;
	private static final long CLOSE_CALL_HOLD_MS = 5_000;

	private final String me;
	private final String map;
	private final ClipRequests clips;
	private final long createdMs;

	private String difficulty = "Normal";
	private final TreeMap<Integer, Long> roundStarts = new TreeMap<>();
	private int round;
	private boolean ended;
	private boolean won;
	private long endMs;

	private int goldEarned;
	private int goldDrops;
	private final Map<String, Integer> earnedBy = new LinkedHashMap<>();
	private int goldSpent;
	private final Map<String, Integer> spentBy = new LinkedHashMap<>();
	private Integer lastGold;
	private final List<long[]> unexplainedSpends = new ArrayList<>(); // {amount, atMs}
	private final List<Label> unusedLabels = new ArrayList<>();

	private record Label(String category, long atMs) {
	}

	private final List<JsonObject> luckyChest = new ArrayList<>();
	private final Map<String, Integer> powerUps = new LinkedHashMap<>();
	private final List<JsonObject> doors = new ArrayList<>();
	private int windowsRepaired;

	private int downs;
	private int revivesGiven;
	private int revivesReceived;
	private long downedMs;
	private Long downedSince;
	private final Map<String, Integer> knockedBy = new LinkedHashMap<>();
	private final Set<String> teammatesDown = new HashSet<>();

	private Float health;
	private float maxHealth = 20;
	private double damageTaken;
	private Float minHealth;
	private Long closeCallAt;

	private int shots;
	private int hits;
	private int headshots;
	private final Map<String, int[]> byWeapon = new LinkedHashMap<>(); // {shots, hits, headshots}
	private final TreeMap<Integer, int[]> byRound = new TreeMap<>();

	public ZombiesGame(String me, String map, long createdMs, ClipRequests clips) {
		this.me = me;
		this.map = map == null || map.isBlank() ? "Unknown map" : map;
		this.createdMs = createdMs;
		this.clips = clips;
	}

	public void title(String raw, long now) {
		String text = Text.plain(raw);
		difficulty(text);
		Matcher round = ROUND.matcher(text);
		if (round.matches() && !ended) {
			int n = Integer.parseInt(round.group(1));
			roundStarts.putIfAbsent(n, now);
			this.round = Math.max(this.round, n);
		} else if (text.equals("Game Over!")) {
			end(now, false);
		} else if (text.startsWith("You Win")) {
			// Unverified: Hypixel's win title is not in any reference mod.
			end(now, true);
		}
	}

	public void subtitle(String raw, long now) {
		difficulty(Text.plain(raw));
	}

	public void actionBar(String raw, long now) {
		message(Text.plain(raw), now);
	}

	public void chat(String raw, long now) {
		String text = Text.plain(raw);
		difficulty(text);
		message(text, now);
	}

	private void message(String text, long now) {
		Matcher m;
		if ((m = GOLD.matcher(text)).matches()) {
			int amount = Integer.parseInt(m.group(1));
			goldEarned += amount;
			goldDrops++;
			earnedBy.merge(m.group(2) == null ? "Kills" : m.group(2), amount, Integer::sum);
		} else if ((m = PURCHASE.matcher(text)).matches()) {
			label("Weapons & perks", now);
		} else if ((m = MY_LUCKY.matcher(text)).matches()) {
			JsonObject roll = new JsonObject();
			roll.addProperty("item", m.group(1));
			roll.addProperty("round", round);
			luckyChest.add(roll);
			label("Lucky Chest", now);
		} else if ((m = OPENED.matcher(text)).matches()) {
			if (m.group(1).equalsIgnoreCase(me)) {
				JsonObject door = new JsonObject();
				door.addProperty("name", m.group(2));
				door.addProperty("round", round);
				door.addProperty("atMs", elapsed(now));
				doors.add(door);
				label("Doors", now);
			}
		} else if ((m = POWER_UP.matcher(text)).matches()) {
			powerUps.merge(m.group(2), 1, Integer::sum);
		} else if ((m = KNOCKED.matcher(text)).matches()) {
			knocked(m.group(1), m.group(2), now);
		} else if ((m = REVIVED.matcher(text)).matches()) {
			revived(m.group(1), m.group(2), now);
		} else if ((m = MADE_IT.matcher(text)).matches()) {
			round = Integer.parseInt(m.group(1));
			end(now, false);
		} else if (text.equals(WINDOW_DONE)) {
			windowsRepaired++;
		}
	}

	private void knocked(String who, String by, long now) {
		if (who.equalsIgnoreCase(me)) {
			downs++;
			downedSince = now;
			closeCallAt = null;
			knockedBy.merge(by, 1, Integer::sum);
		} else {
			teammatesDown.add(who.toLowerCase());
		}
	}

	private void revived(String reviver, String revived, long now) {
		if (revived.equalsIgnoreCase(me)) {
			revivesReceived++;
			standUp(now);
			return;
		}
		int downBefore = teammatesDown.size();
		teammatesDown.remove(revived.toLowerCase());
		if (!reviver.equalsIgnoreCase(me)) {
			return;
		}
		revivesGiven++;
		if (downBefore >= 2) {
			clips.clip("team-save", "Picked up " + revived + " with " + downBefore + " down", 1_000);
		} else if (health != null && health <= maxHealth * 0.4f) {
			clips.clip("clutch-revive", "Revived " + revived + " on " + hearts(health), 1_000);
		}
	}

	private void standUp(long now) {
		if (downedSince != null) {
			downedMs += now - downedSince;
			downedSince = null;
		}
	}

	public void sidebar(List<String> rawLines, long now) {
		for (String raw : rawLines) {
			String line = Text.plain(raw);
			difficulty(line);
			int colon = line.indexOf(':');
			if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase(me)) {
				try {
					gold(Text.parseInt(line.substring(colon + 1)), now);
				} catch (NumberFormatException ignored) {
					// Not a gold line after all, e.g. a status like "REVIVE".
				}
			}
		}
	}

	private void gold(int value, long now) {
		if (lastGold != null && value < lastGold) {
			int spent = lastGold - value;
			Label label = takeLabel(now);
			if (label != null) {
				spend(label.category(), spent);
			} else {
				unexplainedSpends.add(new long[]{spent, now});
			}
		}
		lastGold = value;
	}

	private void label(String category, long now) {
		for (int i = 0; i < unexplainedSpends.size(); i++) {
			long[] spend = unexplainedSpends.get(i);
			if (now - spend[1] <= SPEND_MATCH_MS) {
				unexplainedSpends.remove(i);
				spend(category, (int) spend[0]);
				return;
			}
		}
		unusedLabels.add(new Label(category, now));
	}

	private Label takeLabel(long now) {
		unusedLabels.removeIf(l -> now - l.atMs() > SPEND_MATCH_MS);
		return unusedLabels.isEmpty() ? null : unusedLabels.removeFirst();
	}

	private void spend(String category, int amount) {
		goldSpent += amount;
		spentBy.merge(category, amount, Integer::sum);
	}

	public void health(float hp, float max, long now) {
		if (max > 0) {
			maxHealth = max;
		}
		if (health != null && hp < health) {
			damageTaken += health - hp;
		}
		health = hp;
		if (downedSince == null && hp > 0) {
			minHealth = minHealth == null ? hp : Math.min(minHealth, hp);
			if (hp <= maxHealth * 0.15f && closeCallAt == null) {
				closeCallAt = now;
			}
		}
	}

	/** Settles what only time can settle: unexplained spends and close calls that held. */
	public void tick(long now) {
		unexplainedSpends.removeIf(spend -> {
			if (now - spend[1] > SPEND_MATCH_MS) {
				spend("Other", (int) spend[0]);
				return true;
			}
			return false;
		});
		if (closeCallAt != null && now - closeCallAt >= CLOSE_CALL_HOLD_MS) {
			if (downedSince == null && !ended) {
				clips.clip("close-call", "Survived on " + hearts(minHealth == null ? 0 : minHealth), 0);
			}
			closeCallAt = null;
		}
	}

	public void shot(ShotTracker.Outcome outcome) {
		if (ended) {
			return;
		}
		int[] w = byWeapon.computeIfAbsent(outcome.weapon().isBlank() ? "Gun" : outcome.weapon(), k -> new int[3]);
		int[] r = byRound.computeIfAbsent(Math.max(round, 1), k -> new int[3]);
		shots++;
		w[0]++;
		r[0]++;
		if (outcome.hit()) {
			hits++;
			w[1]++;
			r[1]++;
		}
		if (outcome.headshot()) {
			headshots++;
			w[2]++;
			r[2]++;
		}
	}

	/** Leaving or a game over. Idempotent. */
	public void end(long now, boolean won) {
		if (ended) {
			return;
		}
		tick(now + SPEND_MATCH_MS + 1);
		standUp(now);
		ended = true;
		this.won = won;
		endMs = now;
	}

	private void difficulty(String text) {
		Matcher m = DIFFICULTY.matcher(text);
		if (m.find()) {
			difficulty = m.group(1) != null ? m.group(1) : m.group(2);
		}
	}

	private long zeroMs() {
		return roundStarts.isEmpty() ? createdMs : roundStarts.firstEntry().getValue();
	}

	private long elapsed(long now) {
		return (ended ? endMs : now) - zeroMs();
	}

	/** Each finished round's length, in order; the last round counts once the game is over. */
	public List<Long> splits() {
		List<Long> splits = new ArrayList<>();
		Long previous = null;
		for (long start : roundStarts.values()) {
			if (previous != null) {
				splits.add(start - previous);
			}
			previous = start;
		}
		if (ended && previous != null) {
			splits.add(endMs - previous);
		}
		return splits;
	}

	/** Time from the first round until round {@code n} began, or -1. */
	public long cumulativeAt(int n) {
		Long start = roundStarts.get(n);
		return start == null ? -1 : start - zeroMs();
	}

	public int round() {
		return round;
	}

	public boolean started() {
		return !roundStarts.isEmpty();
	}

	public boolean ended() {
		return ended;
	}

	public boolean won() {
		return won;
	}

	public String map() {
		return map;
	}

	public String difficulty() {
		return difficulty;
	}

	public long durationMs() {
		return ended ? endMs - zeroMs() : -1;
	}

	public int shots() {
		return shots;
	}

	public int hits() {
		return hits;
	}

	public int headshots() {
		return headshots;
	}

	public int goldEarned() {
		return goldEarned;
	}

	public int downs() {
		return downs;
	}

	public int revivesGiven() {
		return revivesGiven;
	}

	public JsonObject snapshot(long now, PersonalBests.Run pb) {
		JsonObject o = new JsonObject();
		o.addProperty("map", map);
		o.addProperty("difficulty", difficulty);
		o.addProperty("round", round);
		o.addProperty("started", started());
		o.addProperty("ended", ended);
		o.addProperty("won", won);
		long zero = zeroMs();
		o.addProperty("elapsedMs", started() ? elapsed(now) : 0);
		// Absolute times so an overlay on the same machine can run its own clock between updates.
		o.addProperty("zeroEpochMs", zero);
		Long roundStart = roundStarts.isEmpty() ? null : roundStarts.lastEntry().getValue();
		if (roundStart != null) {
			o.addProperty("roundStartEpochMs", roundStart);
		}
		if (ended) {
			o.addProperty("endEpochMs", endMs);
		}

		JsonArray splits = new JsonArray();
		int i = 0;
		List<Long> lengths = splits();
		for (int n : roundStarts.keySet()) {
			if (i >= lengths.size()) {
				break;
			}
			JsonObject split = new JsonObject();
			split.addProperty("round", n);
			split.addProperty("ms", lengths.get(i));
			long reached = roundStarts.get(n) - zero + lengths.get(i);
			split.addProperty("cumulativeMs", reached);
			long pbAt = pb == null ? -1 : pb.reachedAt(n + 1);
			if (pbAt >= 0) {
				split.addProperty("deltaMs", reached - pbAt);
			}
			splits.add(split);
			i++;
		}
		o.add("splits", splits);
		if (pb != null) {
			JsonObject best = new JsonObject();
			best.addProperty("bestRound", pb.bestRound());
			long nextAt = pb.reachedAt(round + 1);
			if (nextAt >= 0) {
				best.addProperty("nextRoundAtMs", nextAt);
			}
			o.add("pb", best);
		}

		JsonObject gold = new JsonObject();
		gold.addProperty("earned", goldEarned);
		gold.addProperty("drops", goldDrops);
		gold.addProperty("spent", goldSpent);
		if (lastGold != null) {
			gold.addProperty("current", lastGold);
		}
		gold.add("earnedBy", counts(earnedBy));
		gold.add("spentBy", counts(spentBy));
		o.add("gold", gold);

		JsonObject acc = new JsonObject();
		acc.addProperty("shots", shots);
		acc.addProperty("hits", hits);
		acc.addProperty("headshots", headshots);
		JsonArray weapons = new JsonArray();
		byWeapon.forEach((name, c) -> weapons.add(tally("name", name, c)));
		acc.add("byWeapon", weapons);
		JsonArray rounds = new JsonArray();
		byRound.forEach((n, c) -> rounds.add(tally("round", n, c)));
		acc.add("byRound", rounds);
		o.add("accuracy", acc);

		JsonObject survival = new JsonObject();
		survival.addProperty("downs", downs);
		survival.addProperty("revivesGiven", revivesGiven);
		survival.addProperty("revivesReceived", revivesReceived);
		survival.addProperty("downedMs", downedMs + (downedSince == null ? 0 : now - downedSince));
		survival.addProperty("down", downedSince != null);
		survival.addProperty("damageTaken", damageTaken);
		if (minHealth != null) {
			survival.addProperty("minHealth", minHealth);
		}
		if (health != null) {
			survival.addProperty("health", health);
		}
		survival.addProperty("maxHealth", maxHealth);
		survival.add("knockedBy", counts(knockedBy));
		o.add("survival", survival);

		JsonArray chest = new JsonArray();
		luckyChest.forEach(chest::add);
		o.add("luckyChest", chest);
		o.add("powerUps", counts(powerUps));
		JsonArray doorList = new JsonArray();
		doors.forEach(doorList::add);
		o.add("doors", doorList);
		o.addProperty("windowsRepaired", windowsRepaired);
		return o;
	}

	private static JsonObject counts(Map<String, Integer> map) {
		JsonObject o = new JsonObject();
		map.forEach(o::addProperty);
		return o;
	}

	private static JsonObject tally(String key, Object id, int[] c) {
		JsonObject o = new JsonObject();
		if (id instanceof Number n) {
			o.addProperty(key, n);
		} else {
			o.addProperty(key, String.valueOf(id));
		}
		o.addProperty("shots", c[0]);
		o.addProperty("hits", c[1]);
		o.addProperty("headshots", c[2]);
		return o;
	}

	private static String hearts(float hp) {
		float h = hp / 2f;
		return (h == Math.floor(h) ? String.valueOf((int) h) : String.valueOf(h)) + (h == 1 ? " heart" : " hearts");
	}
}
