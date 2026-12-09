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
		assertThat(card.getWidth()).isEqualTo(1200);
		assertThat(card.getHeight()).isEqualTo(675);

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
	void leavingMidGameEndsItWithoutABestFromNothing() {
		module.location("ARCADE", "ZOMBIES_BAD_BLOOD", "Bad Blood");
		module.title("Round 1");
		now += 10_000;
		module.location("LOBBY", "LOBBY", null);
		module.tick();

		assertThat(hub.state().getAsJsonObject("zombies").get("ended").getAsBoolean()).isTrue();
		assertThat(hub.state().getAsJsonObject("session").get("games").getAsInt()).isEqualTo(1);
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
	void signalsOfAGameAreRecordedForCheckingThePatterns() throws Exception {
		config.recordSignals = true;
		playGame(2, 10_000);
		try (var files = Files.list(dir.resolve("recordings"))) {
			Path rec = files.findFirst().orElseThrow();
			assertThat(Files.readString(rec)).contains("\"k\":\"title\"").contains("Round 1").contains("+10 Gold");
		}
	}
}
