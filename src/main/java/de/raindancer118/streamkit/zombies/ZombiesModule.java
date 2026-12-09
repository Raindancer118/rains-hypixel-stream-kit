package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonObject;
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
import java.util.List;
import java.util.Locale;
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

	private String me = "";
	private boolean inZombies;
	private ZombiesGame game;
	private PersonalBests.Run bestAtStart;
	private boolean newBestClipped;
	private boolean finished;
	private boolean dirty;
	private long lastPublish;

	public ZombiesModule(Path dir, StateHub hub, ClipDirector clips, Supplier<Config> config, Executor io, LongSupplier clock) {
		this.dir = dir;
		this.hub = hub;
		this.clips = clips;
		this.config = config;
		this.io = io;
		this.clock = clock;
		this.bests = new PersonalBests(dir.resolve("bests.json"));
		this.recorder = new Recorder(dir.resolve("recordings"));
	}

	public void ownName(String name) {
		me = name == null ? "" : name;
	}

	/** From Hypixel's location packet. Zombies modes are ZOMBIES_DEAD_END and friends. */
	public void location(String serverType, String mode, String map) {
		boolean zombies = "ARCADE".equalsIgnoreCase(serverType) && mode != null && mode.toUpperCase(Locale.ROOT).startsWith("ZOMBIES");
		long now = clock.getAsLong();
		if (game != null && !finished) {
			if (game.started()) {
				game.end(now, false);
				finish();
			} else {
				game = null;
				recorder.stop();
			}
		}
		inZombies = zombies;
		if (zombies) {
			game = new ZombiesGame(me, map, now, this::requestClip);
			finished = false;
			newBestClipped = false;
			bestAtStart = null;
			if (config.get().recordSignals) {
				recorder.start(map == null ? "zombies" : map, now);
				recorder.write("location", mode + " | " + map, now);
			}
		}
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
		if (game == null || finished) {
			return;
		}
		game.sidebar(lines, clock.getAsLong());
		dirty = true;
	}

	/** Recorded only when it changes; the sidebar is read every few ticks. */
	public void sidebarChanged(List<String> lines) {
		if (game != null && !finished) {
			recorder.write("sidebar", String.join(" | ", lines), clock.getAsLong());
		}
	}

	public void health(float hp, float max) {
		if (game == null || finished) {
			return;
		}
		game.health(hp, max, clock.getAsLong());
		dirty = true;
	}

	public void shot(ShotTracker.Outcome outcome) {
		if (game == null || finished || !game.started()) {
			return;
		}
		game.shot(outcome);
		dirty = true;
	}

	public boolean inGame() {
		return inZombies && game != null && game.started() && !finished;
	}

	public void tick() {
		long now = clock.getAsLong();
		if (game != null && !finished) {
			game.tick(now);
			if (game.ended()) {
				finish();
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

	/** The live snapshot for the in-game HUD, or null outside a game. */
	public JsonObject live() {
		return game != null && game.started() ? snapshot() : null;
	}

	public Path latestRecap() {
		return dir.resolve("recaps/latest.png");
	}

	private void feed(String kind, String text, java.util.function.Consumer<ZombiesGame> action) {
		if (game == null || finished) {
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
		return o;
	}

	private void publish() {
		lastPublish = clock.getAsLong();
		dirty = false;
		if (game != null && game.started()) {
			hub.put("zombies", snapshot());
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
		hub.put("zombies", snap);
		session.add(g);
		hub.put("session", session.json());

		long[] reached = new long[g.round() + 1];
		for (int r = 0; r <= g.round(); r++) {
			reached[r] = g.cumulativeAt(r);
		}
		bests.offer(g.map(), g.difficulty(), g.round(), g.durationMs(), g.won(), reached);

		JsonObject record = new JsonObject();
		record.addProperty("date", LocalDateTime.now().toString());
		record.addProperty("map", g.map());
		record.addProperty("difficulty", g.difficulty());
		record.addProperty("round", g.round());
		record.addProperty("won", g.won());
		record.addProperty("durationMs", g.durationMs());
		record.add("gold", snap.get("gold"));
		record.add("accuracy", snap.get("accuracy"));
		record.add("survival", snap.get("survival"));
		boolean png = config.get().recapPng;
		io.execute(() -> {
			try {
				Files2.appendLine(dir.resolve("games.jsonl"), record.toString());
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
}
