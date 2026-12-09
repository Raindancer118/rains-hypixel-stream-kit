package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import de.raindancer118.streamkit.core.ClipDirector;
import de.raindancer118.streamkit.core.Config;
import de.raindancer118.streamkit.core.Files2;
import de.raindancer118.streamkit.core.Recorder;
import de.raindancer118.streamkit.core.StateHub;
import de.raindancer118.streamkit.core.Text;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * The Zombies module: notices Zombies through the Hypixel location, runs a {@link ZombiesGame} per
 * game and turns finished games into a recap, a record, a personal best and session totals.
 *
 * <p>Called on the client thread only. File work goes to {@code io}.
 */
public final class ZombiesModule {
	private static final long PUBLISH_EVERY_MS = 250;
	/** How long a left game waits for a /rejoin or reconnect before it counts as over. */
	static final long REJOIN_WINDOW_MS = 5 * 60_000;
	private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm");

	private final Path dir;
	private final StateHub hub;
	private final ClipDirector clips;
	private final Supplier<Config> config;
	private final Executor io;
	private final LongSupplier clock;
	private final PersonalBests bests;
	private final Session session = new Session();
	private final Recorder recorder;
	private final Map<String, String> lastRecorded = new ConcurrentHashMap<>();

	private String me = "";
	private boolean inZombies;
	private ZombiesGame game;
	private String gameMode;
	private String gameServer;
	private Long awaySince;
	private PersonalBests.Run bestAtStart;
	private boolean newBestClipped;
	private boolean finished;
	private boolean dirty;
	private long lastPublish;
	private volatile JsonObject lastGame;
	private volatile JsonObject current;

	public ZombiesModule(Path dir, StateHub hub, ClipDirector clips, Supplier<Config> config, Executor io, LongSupplier clock) {
		this.dir = dir;
		this.hub = hub;
		this.clips = clips;
		this.config = config;
		this.io = io;
		this.clock = clock;
		this.bests = new PersonalBests(dir.resolve("bests.json"));
		this.recorder = new Recorder(dir.resolve("recordings"));
		this.lastGame = readJson(dir.resolve("last-game.json"));
		hub.setDemo(demo());
	}

	/** The bundled sample game with its views, so ?demo shows exactly what a real game would. */
	static JsonObject demo() {
		try (var in = ZombiesModule.class.getResourceAsStream("/assets/rainsstreamkit/web/demo.json")) {
			if (in == null) {
				return new JsonObject();
			}
			JsonObject sample = JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
			JsonObject z = sample.getAsJsonObject("zombies");
			JsonObject ended = z.deepCopy();
			ended.addProperty("ended", true);
			JsonObject views = new JsonObject();
			views.add("stats", Boards.stats(z, java.util.Set.of()).json());
			views.add("splits", Boards.splits(z, 8).json());
			views.add("weapons", Boards.weapons(z).json());
			com.google.gson.JsonArray tip = new com.google.gson.JsonArray();
			Boards.tooltip(ended).forEach(tip::add);
			views.add("recap", tip);
			z.add("views", views);
			sample.getAsJsonObject("session").add("board", Boards.session(sample.getAsJsonObject("session")).json());
			return sample;
		} catch (IOException | RuntimeException e) {
			return new JsonObject();
		}
	}

	public void ownName(String name) {
		me = name == null ? "" : name;
	}

	/** From Hypixel's location packet. Zombies modes are ZOMBIES_DEAD_END and friends. */
	public void location(String serverType, String mode, String map) {
		location(serverType, mode, map, null);
	}

	/**
	 * A running game survives leaving it: a disconnect or /lobby only pauses it, and coming back to
	 * the same server (a reconnect or /rejoin) continues it. It ends when another game starts or
	 * the rejoin window passes.
	 */
	public void location(String serverType, String mode, String map, String server) {
		boolean zombies = "ARCADE".equalsIgnoreCase(serverType) && mode != null && mode.toUpperCase(Locale.ROOT).startsWith("ZOMBIES");
		long now = clock.getAsLong();
		if (game != null && !finished) {
			if (game.started()) {
				if (zombies && sameGame(mode, map, server)) {
					inZombies = true;
					awaySince = null;
					recorder.write("rejoin", mode + " | " + map + " | " + server, now);
					dirty = true;
					return;
				}
				if (!zombies) {
					if (awaySince == null) {
						awaySince = now;
						recorder.write("left", serverType + " | " + mode + " | " + server, now);
					}
					inZombies = false;
					return;
				}
				endAway(now);
			} else {
				game = null;
				recorder.stop();
			}
		}
		awaySince = null;
		inZombies = zombies;
		if (zombies) {
			game = new ZombiesGame(me, map, now, this::requestClip);
			gameMode = mode;
			gameServer = server;
			finished = false;
			newBestClipped = false;
			bestAtStart = null;
			if (config.get().recordSignals) {
				lastRecorded.clear();
				recorder.start(map == null ? "zombies" : map, now);
				recorder.write("location", mode + " | " + map + " | " + server, now);
			}
		}
	}

	/** The client is closing: a game left for a rejoin is over now. */
	public void close() {
		if (game != null && !finished && game.started() && awaySince != null) {
			endAway(clock.getAsLong());
		}
		recorder.stop();
	}

	private boolean sameGame(String mode, String map, String server) {
		if (server != null && gameServer != null) {
			return server.equals(gameServer);
		}
		return mode.equalsIgnoreCase(gameMode) && java.util.Objects.equals(map, game.map());
	}

	/** Ends the running game, dated to when it was left if it was. */
	private void endAway(long now) {
		game.end(awaySince != null ? awaySince : now, false);
		awaySince = null;
		finish();
	}

	public void chat(String text) {
		feed("chat", text, g -> g.chat(text, clock.getAsLong()));
	}

	public void actionBar(String text) {
		feed("actionbar", text, g -> g.actionBar(text, clock.getAsLong()));
	}

	public void title(String text) {
		feed("title", text, g -> {
			int before = g.round();
			boolean wasStarted = g.started();
			g.title(text, clock.getAsLong());
			if (!wasStarted && g.started()) {
				bestAtStart = bests.get(g.map(), g.difficulty());
			}
			if (g.round() != before) {
				checkNewBest(g);
			}
		});
	}

	public void subtitle(String text) {
		feed("subtitle", text, g -> g.subtitle(text, clock.getAsLong()));
	}

	public void sidebar(List<String> lines) {
		if (!present()) {
			return;
		}
		game.sidebar(lines, clock.getAsLong());
		dirty = true;
	}

	/** Recorded only when it changes; the sidebar is read every few ticks. */
	public void sidebarChanged(List<String> lines) {
		if (present()) {
			recorder.write("sidebar", String.join(" | ", lines), clock.getAsLong());
		}
	}

	public void health(float hp, float max) {
		if (!present()) {
			return;
		}
		game.health(hp, max, clock.getAsLong());
		dirty = true;
	}

	public void shot(ShotTracker.Outcome outcome) {
		if (!present() || !game.started()) {
			return;
		}
		game.shot(outcome);
		recorder.write("shot", outcome.toString(), clock.getAsLong());
		dirty = true;
	}

	/** True while this game is being recorded; check before building an expensive line. */
	public boolean recording() {
		return recorder.recording();
	}

	/** A raw signal (packet, snapshot, input) for the recording. Thread-safe. */
	public void record(String kind, String value) {
		recorder.write(kind, value, clock.getAsLong());
	}

	/** The held gun as one line; recorded only when something about it changed. */
	public void gun(String state) {
		recordChanged("gun", state);
	}

	/** Records {@code value} only if it differs from the last one of this kind. */
	public void recordChanged(String kind, String value) {
		if (recorder.recording() && !value.equals(lastRecorded.put(kind, value))) {
			record(kind, value);
		}
	}

	/** A game is running and the player is in it, not away waiting for a rejoin. */
	private boolean present() {
		return game != null && !finished && awaySince == null;
	}

	public boolean inGame() {
		return inZombies && game != null && game.started() && !finished;
	}

	public void tick() {
		recorder.flushIfDue(clock.getAsLong());
		long now = clock.getAsLong();
		if (game != null && !finished) {
			if (awaySince != null && now - awaySince > REJOIN_WINDOW_MS) {
				endAway(now);
			} else {
				game.tick(now);
				if (game.ended()) {
					finish();
				}
			}
		}
		if (dirty && now - lastPublish >= PUBLISH_EVERY_MS) {
			publish();
		}
	}

	public Session session() {
		return session;
	}

	public void resetSession() {
		session.reset();
		hub.put("session", session.json());
	}

	public void clipSaved() {
		session.clip();
		hub.put("session", session.json());
	}

	/** The running game as last published (at most 250 ms old), or null outside a running game. */
	public JsonObject live() {
		return inGame() ? current : null;
	}

	/** The final snapshot of the last finished game, also across restarts, or null. */
	public JsonObject lastGame() {
		return lastGame;
	}

	/** Up to {@code limit} finished games from games.jsonl, newest first. Reads the file; call it off the hot path. */
	public List<JsonObject> history(int limit) {
		Path file = dir.resolve("games.jsonl");
		if (!Files.exists(file)) {
			return List.of();
		}
		List<String> lines;
		try {
			lines = Files.readAllLines(file);
		} catch (IOException e) {
			return List.of();
		}
		List<JsonObject> games = new ArrayList<>();
		for (int i = lines.size() - 1; i >= 0 && games.size() < limit; i--) {
			JsonObject game = parse(lines.get(i));
			if (game != null) {
				games.add(game);
			}
		}
		return Collections.unmodifiableList(games);
	}

	public Map<String, PersonalBests.Run> bests() {
		return bests.all();
	}

	public Path latestRecap() {
		return dir.resolve("recaps/latest.png");
	}

	private void feed(String kind, String text, java.util.function.Consumer<ZombiesGame> action) {
		if (!present()) {
			return;
		}
		recorder.write(kind, text, clock.getAsLong());
		action.accept(game);
		dirty = true;
		if (game.ended()) {
			finish();
		}
	}

	private void checkNewBest(ZombiesGame g) {
		if (bestAtStart != null && !newBestClipped && g.round() > bestAtStart.bestRound()) {
			newBestClipped = true;
			requestClip("new-best", "New best on " + g.map() + ": round " + g.round(), 0);
		}
	}

	private void requestClip(String reason, String label, long delayMs) {
		Config c = config.get();
		boolean wanted = switch (reason) {
			case "clutch-revive", "team-save" -> c.clipRevive;
			case "close-call" -> c.clipCloseCall;
			case "new-best" -> c.clipNewBest;
			case "win" -> c.clipWin;
			default -> true;
		};
		if (wanted && c.clipsEnabled) {
			clips.request(reason, label, delayMs);
		}
	}

	private JsonObject snapshot() {
		long now = clock.getAsLong();
		PersonalBests.Run pb = bestAtStart != null ? bestAtStart : (game.started() ? bests.get(game.map(), game.difficulty()) : null);
		JsonObject o = game.snapshot(now, pb);
		o.addProperty("player", me);
		o.addProperty("newBest", pb == null ? finished : game.round() > pb.bestRound()
				|| (finished && game.won() && !pb.won() && game.round() == pb.bestRound()));
		JsonObject views = new JsonObject();
		views.add("stats", Boards.stats(o, config.get().hiddenLines).json());
		views.add("splits", Boards.splits(o, 8).json());
		views.add("weapons", Boards.weapons(o).json());
		if (finished) {
			com.google.gson.JsonArray tip = new com.google.gson.JsonArray();
			Boards.tooltip(o).forEach(tip::add);
			views.add("recap", tip);
		}
		o.add("views", views);
		return o;
	}

	private void publish() {
		lastPublish = clock.getAsLong();
		dirty = false;
		if (game != null && game.started()) {
			current = snapshot();
			hub.put("zombies", current);
		}
	}

	private void finish() {
		if (finished || game == null) {
			return;
		}
		finished = true;
		recorder.write("end", game.won() ? "won" : "round " + game.round(), clock.getAsLong());
		recorder.stop();
		if (!game.started()) {
			return;
		}
		ZombiesGame g = game;
		if (g.won()) {
			requestClip("win", "Won " + g.map() + " on " + g.difficulty(), 2_000);
		}
		JsonObject snap = snapshot();
		current = snap;
		hub.put("zombies", snap);
		session.add(g);
		hub.put("session", session.json());

		long[] reached = new long[g.round() + 1];
		for (int r = 0; r <= g.round(); r++) {
			reached[r] = g.cumulativeAt(r);
		}
		bests.offer(g.map(), g.difficulty(), g.round(), g.durationMs(), g.won(), reached);

		JsonObject record = snap.deepCopy();
		record.remove("views");
		record.addProperty("date", LocalDateTime.now().withNano(0).toString());
		lastGame = record;
		boolean png = config.get().recapPng;
		io.execute(() -> {
			try {
				Files2.appendLine(dir.resolve("games.jsonl"), record.toString());
				Files2.writeAtomically(dir.resolve("last-game.json"), record.toString());
				if (png) {
					writeRecap(snap);
				}
			} catch (IOException ignored) {
				// The overlay already has the game; a failed file write only loses the archive copy.
			}
		});
	}

	private void writeRecap(JsonObject snap) throws IOException {
		BufferedImage card = RecapCard.render(snap);
		Path recaps = dir.resolve("recaps");
		Files.createDirectories(recaps);
		String name = LocalDateTime.now().format(FILE_DATE) + "_" + Text.plain(snap.get("map").getAsString()).replaceAll("[^A-Za-z0-9]", "")
				+ "_r" + snap.get("round").getAsInt() + ".png";
		Path file = recaps.resolve(name);
		ImageIO.write(card, "png", file.toFile());
		Files.copy(file, recaps.resolve("latest.png"), StandardCopyOption.REPLACE_EXISTING);
		JsonObject event = new JsonObject();
		event.addProperty("url", "/files/recaps/" + name);
		hub.event("recap", event);
	}

	private static JsonObject readJson(Path file) {
		try {
			return Files.exists(file) ? parse(Files.readString(file)) : null;
		} catch (IOException e) {
			return null;
		}
	}

	private static JsonObject parse(String text) {
		try {
			var element = JsonParser.parseString(text);
			return element.isJsonObject() ? element.getAsJsonObject() : null;
		} catch (JsonParseException e) {
			return null;
		}
	}
}
