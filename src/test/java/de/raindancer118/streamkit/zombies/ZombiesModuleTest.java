package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonObject;
import de.raindancer118.streamkit.core.ClipDirector;
import de.raindancer118.streamkit.core.Config;
import de.raindancer118.streamkit.core.StateHub;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

class ZombiesModuleTest {
	private static final String ME = "Raindancer118";

	@TempDir
	Path dir;

	private long now;
	private final List<ClipDirector.Clip> clips = new ArrayList<>();
	private StateHub hub;
	private ClipDirector director;
	private Config config;
	private ZombiesModule module;

	@BeforeEach
	void setUp() {
		now = 1_700_000_000_000L;
		hub = new StateHub();
		config = new Config();
		director = new ClipDirector(() -> CompletableFuture.completedFuture("clip.mkv"), () -> now, 0, clips::add);
		module = new ZombiesModule(dir, hub, director, () -> config, Runnable::run, () -> now);
		module.ownName(ME);
	}

	private void playGame(int lastRound, long roundMs) {
		module.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End");
		for (int r = 1; r <= lastRound; r++) {
			module.title("§cRound " + r);
			module.actionBar("+10 Gold");
			module.shot(new ShotTracker.Outcome(r, "Pistol", true, r % 2 == 0));
			now += roundMs;
			module.tick();
			director.tick();
		}
		module.title("§cGame Over!");
		module.chat("You made it to Round " + lastRound + "!");
		module.tick();
		director.tick();
	}

	@Test
	void aFinishedGameLeavesARecapARecordAndABest() throws Exception {
		playGame(3, 30_000);

		JsonObject z = hub.state().getAsJsonObject("zombies");
		assertThat(z.get("ended").getAsBoolean()).isTrue();
		assertThat(z.get("round").getAsInt()).isEqualTo(3);
		assertThat(z.get("player").getAsString()).isEqualTo(ME);
		assertThat(z.get("newBest").getAsBoolean()).isTrue();

		Path latest = dir.resolve("recaps/latest.png");
		assertThat(latest).exists();
		BufferedImage card = ImageIO.read(latest.toFile());
		assertThat(card.getWidth()).isPositive();

		assertThat(Files.readAllLines(dir.resolve("games.jsonl"))).singleElement().asString()
				.contains("\"map\":\"Dead End\"").contains("\"round\":3");
		assertThat(new PersonalBests(dir.resolve("bests.json")).get("Dead End", "Normal").bestRound()).isEqualTo(3);

		JsonObject session = hub.state().getAsJsonObject("session");
		assertThat(session.get("games").getAsInt()).isEqualTo(1);
		assertThat(session.get("bestRound").getAsInt()).isEqualTo(3);
		assertThat(session.get("shots").getAsInt()).isEqualTo(3);
	}

	@Test
	void passingTheOldBestDuringAGameAsksForOneClip() {
		playGame(3, 30_000);
		clips.clear();

		playGame(5, 30_000);
		assertThat(clips).filteredOn(c -> c.reason().equals("new-best")).hasSize(1);
		assertThat(hub.state().getAsJsonObject("session").get("games").getAsInt()).isEqualTo(2);
	}

	@Test
	void switchedOffTriggersAskForNothing() {
		config.clipNewBest = false;
		playGame(3, 30_000);
		playGame(5, 30_000);
		assertThat(clips).noneMatch(c -> c.reason().equals("new-best"));
	}

	@Test
	void leavingMidGameEndsItOnceTheRejoinWindowHasPassed() {
		module.location("ARCADE", "ZOMBIES_BAD_BLOOD", "Bad Blood", "mini12A");
		module.title("Round 1");
		now += 10_000;
		module.location("LOBBY", "LOBBY", null, "lobby3");
		module.tick();
		assertThat(module.inGame()).isFalse();
		assertThat(hub.state().getAsJsonObject("zombies").get("ended").getAsBoolean()).isFalse();

		now += ZombiesModule.REJOIN_WINDOW_MS + 1;
		module.tick();
		JsonObject z = hub.state().getAsJsonObject("zombies");
		assertThat(z.get("ended").getAsBoolean()).isTrue();
		assertThat(hub.state().getAsJsonObject("session").get("games").getAsInt()).isEqualTo(1);
	}

	@Test
	void aDisconnectAndRejoinIntoTheSameServerIsStillOneGame() {
		module.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End", "mini7B");
		for (int r = 1; r <= 9; r++) {
			module.title("§cRound " + r);
		}
		now += 60_000;
		module.location(null, null, null, null);
		now += 30_000;
		module.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End", "mini7B");
		assertThat(module.inGame()).isTrue();
		module.title("§cRound 10");
		module.title("§cRound 11");
		module.title("§cGame Over!");
		module.chat("You made it to Round 11!");
		module.tick();

		assertThat(Files.exists(dir.resolve("games.jsonl"))).isTrue();
		assertThat(readLines(dir.resolve("games.jsonl"))).singleElement().asString().contains("\"round\":11");
	}

	@Test
	void aDifferentZombiesServerEndsTheOldGameAndStartsANewOne() {
		module.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End", "mini7B");
		module.title("§cRound 4");
		module.location(null, null, null, null);
		module.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End", "mini9C");
		module.tick();

		assertThat(readLines(dir.resolve("games.jsonl"))).singleElement().asString().contains("\"round\":4");
		assertThat(module.inGame()).isFalse();
	}

	@Test
	void closingTheClientWhileAwaySavesTheGame() {
		module.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End", "mini7B");
		module.title("§cRound 6");
		module.location(null, null, null, null);
		module.close();

		assertThat(readLines(dir.resolve("games.jsonl"))).singleElement().asString().contains("\"round\":6");
	}

	private static List<String> readLines(Path file) {
		try {
			return Files.readAllLines(file);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	@Test
	void aLobbyWithoutRoundsIsNotAGame() {
		module.location("ARCADE", "ZOMBIES_PRISON", "Prison");
		module.location("ARCADE", "LOBBY", null);
		module.tick();
		assertThat(hub.state().has("session") && hub.state().getAsJsonObject("session").get("games").getAsInt() > 0).isFalse();
		assertThat(dir.resolve("games.jsonl")).doesNotExist();
	}

	@Test
	void otherGamesAreIgnored() {
		module.location("BEDWARS", "BEDWARS_EIGHT_ONE", "Lighthouse");
		module.title("Round 1");
		module.tick();
		assertThat(hub.state().has("zombies")).isFalse();
	}

	@Test
	void theLastGameStaysOpenForTheStatsScreenAndSurvivesARestart() {
		assertThat(module.lastGame()).isNull();
		playGame(4, 20_000);

		assertThat(module.lastGame().get("round").getAsInt()).isEqualTo(4);
		assertThat(module.lastGame().getAsJsonObject("accuracy").get("shots").getAsInt()).isEqualTo(4);

		ZombiesModule restarted = new ZombiesModule(dir, hub, director, () -> config, Runnable::run, () -> now);
		assertThat(restarted.lastGame().get("round").getAsInt()).isEqualTo(4);
	}

	@Test
	void historyKeepsWholeGamesNewestFirst() {
		playGame(2, 10_000);
		now += 60_000;
		playGame(5, 10_000);

		List<JsonObject> history = module.history(10);
		assertThat(history).hasSize(2);
		assertThat(history.get(0).get("round").getAsInt()).isEqualTo(5);
		assertThat(history.get(0).has("date")).isTrue();
		assertThat(history.get(0).getAsJsonArray("splits")).hasSize(5);
		assertThat(history.get(1).get("round").getAsInt()).isEqualTo(2);
		assertThat(module.history(1)).hasSize(1);
	}

	@Test
	void aBrokenHistoryLineIsSkipped() throws Exception {
		playGame(2, 10_000);
		Files.writeString(dir.resolve("games.jsonl"), "{not json\n", java.nio.file.StandardOpenOption.APPEND);
		assertThat(module.history(10)).hasSize(1);
	}

	@Test
	void bestsAreListedPerMapAndDifficulty() {
		playGame(3, 10_000);
		module.location("ARCADE", "ZOMBIES_BAD_BLOOD", "Bad Blood");
		module.title("Round 1");
		module.title("Game Over!");
		module.tick();

		assertThat(module.bests()).containsOnlyKeys("Dead End | Normal", "Bad Blood | Normal");
		assertThat(module.bests().get("Dead End | Normal").bestRound()).isEqualTo(3);
	}

	@Test
	void theDemoForPlacingOverlaysCarriesEveryView() throws Exception {
		JsonObject demo = hub.demo();
		JsonObject views = demo.getAsJsonObject("zombies").getAsJsonObject("views");
		assertThat(views.keySet()).contains("stats", "splits", "weapons", "recap");
		assertThat(demo.getAsJsonObject("session").has("board")).isTrue();
		// Kept for rendering the overlays outside the game.
		Files.writeString(Path.of("build", "demo-state.json"), demo.toString());
	}

	@Test
	void signalsOfAGameAreRecordedForCheckingThePatterns() throws Exception {
		config.recordSignals = true;
		playGame(2, 10_000);
		try (var files = Files.list(dir.resolve("recordings"))) {
			Path rec = files.findFirst().orElseThrow();
			assertThat(rec.toString()).endsWith(".jsonl.gz");
			assertThat(read(rec)).contains("\"k\":\"title\"").contains("Round 1").contains("+10 Gold");
		}
	}

	@Test
	void heldGunIsRecordedOnlyWhenItChanges() throws Exception {
		config.recordSignals = true;
		module.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End");
		module.gun("slot 1 | Rifle | count 30 | damage 0/131 | level 120 | xp 0.00");
		module.gun("slot 1 | Rifle | count 30 | damage 0/131 | level 120 | xp 0.00");
		module.gun("slot 1 | Rifle | count 29 | damage 0/131 | level 120 | xp 0.00");
		now += 1000;
		module.tick();
		try (var files = Files.list(dir.resolve("recordings"))) {
			String rec = read(files.findFirst().orElseThrow());
			assertThat(rec.split("\"k\":\"gun\"", -1)).hasSize(3);
			assertThat(rec).contains("count 29");
		}
	}

	@Test
	void rawSignalsAreRecordedOnlyDuringAGame() throws Exception {
		config.recordSignals = true;
		module.record("pkt", "before");
		assertThat(module.recording()).isFalse();
		module.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End");
		assertThat(module.recording()).isTrue();
		module.record("pkt", "ClientboundSoundPacket{sound=gun}");
		now += 1000;
		module.tick();
		try (var files = Files.list(dir.resolve("recordings"))) {
			assertThat(read(files.findFirst().orElseThrow())).contains("ClientboundSoundPacket").doesNotContain("before");
		}
	}

	/** The recording is still open, so read what was flushed so far. */
	private static String read(Path gz) throws Exception {
		try (var in = new java.util.zip.GZIPInputStream(Files.newInputStream(gz))) {
			java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
			byte[] buf = new byte[8192];
			try {
				for (int n; (n = in.read(buf)) > 0; ) {
					out.write(buf, 0, n);
				}
			} catch (java.io.EOFException open) {
				// no trailer yet while the game runs
			}
			return out.toString(java.nio.charset.StandardCharsets.UTF_8);
		}
	}
}
