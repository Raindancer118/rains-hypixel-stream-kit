package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ZombiesGameTest {
	private static final String ME = "Raindancer118";

	private final List<String> clips = new ArrayList<>();
	private ZombiesGame game;
	private long now;

	@BeforeEach
	void start() {
		now = 1_000_000;
		game = new ZombiesGame(ME, "Dead End", now, (reason, label, delay) -> clips.add(reason + ":" + label));
	}

	private void at(long ms) {
		now = 1_000_000 + ms;
	}

	@Test
	void roundTitlesBecomeSplits() {
		at(5_000);
		game.title("Round 1", now);
		at(35_000);
		game.title("Round 2", now);
		at(80_000);
		game.title("Round 3", now);

		assertThat(game.round()).isEqualTo(3);
		assertThat(game.splits()).containsExactly(30_000L, 45_000L);
		assertThat(game.cumulativeAt(3)).isEqualTo(75_000L);
	}

	@Test
	void goldMessagesCountAsEarnedWithTheirReason() {
		game.title("Round 1", now);
		game.actionBar("+10 Gold", now);
		game.actionBar("+15 Gold (Critical Hit)", now + 50);
		game.chat("+50 Gold (Bonus Gold)", now + 100);

		JsonObject gold = game.snapshot(now, null).getAsJsonObject("gold");
		assertThat(gold.get("earned").getAsInt()).isEqualTo(75);
		assertThat(gold.getAsJsonObject("earnedBy").get("Critical Hit").getAsInt()).isEqualTo(15);
		assertThat(gold.getAsJsonObject("earnedBy").get("Kills").getAsInt()).isEqualTo(10);
		assertThat(gold.get("drops").getAsInt()).isEqualTo(3);
	}

	@Test
	void sidebarGoldDropsAreSpentAndLabelledByTheNearestPurchase() {
		game.title("Round 1", now);
		game.sidebar(List.of("Zombies Left: 8", ME + ": 1,500", "Friend: 300"), now);

		at(10_000);
		game.sidebar(List.of(ME + ": 500"), now);
		game.chat(ME + " opened Gallery!", now + 300);

		at(20_000);
		game.chat("You purchased Shotgun!", now);
		game.sidebar(List.of(ME + ": 0"), now + 200);

		at(30_000);
		game.sidebar(List.of(ME + ": 0"), now);
		game.sidebar(List.of(ME + ": 250"), now + 100);
		game.sidebar(List.of(ME + ": 150"), now + 200);
		// No purchase message ever explains this one.
		at(40_000);
		game.tick(now);

		JsonObject gold = game.snapshot(now, null).getAsJsonObject("gold");
		assertThat(gold.get("current").getAsInt()).isEqualTo(150);
		assertThat(gold.get("spent").getAsInt()).isEqualTo(1_600);
		JsonObject by = gold.getAsJsonObject("spentBy");
		assertThat(by.get("Doors").getAsInt()).isEqualTo(1_000);
		assertThat(by.get("Weapons & perks").getAsInt()).isEqualTo(500);
		assertThat(by.get("Other").getAsInt()).isEqualTo(100);
	}

	@Test
	void luckyChestRollsAreLogged() {
		game.title("Round 4", now);
		game.chat("You found Rainbow Rifle in the Lucky Chest! You have 10s to claim it before it disappears!", now);
		game.chat("Friend found Puncher in the Lucky Chest!", now);

		assertThat(game.snapshot(now, null).getAsJsonArray("luckyChest")).hasSize(1);
		assertThat(game.snapshot(now, null).getAsJsonArray("luckyChest").get(0).getAsJsonObject().get("item").getAsString())
				.isEqualTo("Rainbow Rifle");
	}

	@Test
	void downsRevivesAndTimeOnTheGround() {
		game.title("Round 7", now);
		game.chat(ME + " was knocked down by Skeleton in Alley! You have 10s to get revived!", now);
		at(6_000);
		game.chat("Friend revived " + ME + "!", now);
		game.chat("Friend was knocked down by Zombie in Office! You have 10s to revive them!", now);
		game.chat(ME + " revived Friend!", now + 2_000);

		JsonObject survival = game.snapshot(now + 2_000, null).getAsJsonObject("survival");
		assertThat(survival.get("downs").getAsInt()).isEqualTo(1);
		assertThat(survival.get("revivesReceived").getAsInt()).isEqualTo(1);
		assertThat(survival.get("revivesGiven").getAsInt()).isEqualTo(1);
		assertThat(survival.get("downedMs").getAsLong()).isEqualTo(6_000L);
		assertThat(survival.get("knockedBy").getAsJsonObject().get("Skeleton").getAsInt()).isEqualTo(1);
	}

	@Test
	void reviveWhileLowAsksForAClip() {
		game.title("Round 12", now);
		game.health(6, 20, now);
		game.chat("Friend was knocked down by Zombie in Office! You have 10s to revive them!", now);
		game.chat(ME + " revived Friend!", now + 1_500);

		assertThat(clips).anyMatch(c -> c.startsWith("clutch-revive:"));
	}

	@Test
	void reviveWithAFullTeamDownIsATeamSave() {
		game.title("Round 20", now);
		game.health(20, 20, now);
		game.chat("Alpha was knocked down by Zombie in Office! You have 10s to revive them!", now);
		game.chat("Bravo was knocked down by Zombie in Office! You have 10s to revive them!", now + 100);
		game.chat(ME + " revived Alpha!", now + 1_000);

		assertThat(clips).anyMatch(c -> c.startsWith("team-save:"));
	}

	@Test
	void survivingOnAHeartIsAClipButDyingIsNot() {
		game.title("Round 5", now);
		game.health(2, 20, now);
		at(1_000);
		game.health(12, 20, now);
		at(8_000);
		game.tick(now);
		assertThat(clips).anyMatch(c -> c.startsWith("close-call:"));

		clips.clear();
		at(60_000);
		game.health(1, 20, now);
		game.chat(ME + " was knocked down by Zombie in Alley! You have 10s to get revived!", now + 500);
		at(70_000);
		game.tick(now);
		assertThat(clips).noneMatch(c -> c.startsWith("close-call:"));
	}

	@Test
	void healthTracksTheClosestCallAndDamage() {
		game.title("Round 1", now);
		game.health(20, 20, now);
		game.health(14, 20, now + 10);
		game.health(20, 20, now + 20);
		game.health(9, 20, now + 30);

		JsonObject survival = game.snapshot(now, null).getAsJsonObject("survival");
		assertThat(survival.get("damageTaken").getAsDouble()).isEqualTo(17.0);
		assertThat(survival.get("minHealth").getAsDouble()).isEqualTo(9.0);
	}

	@Test
	void gameOverEndsTheGameAtTheRoundReached() {
		game.title("Round 1", now);
		at(60_000);
		game.title("Round 2", now);
		at(90_000);
		game.title("Game Over!", now);
		game.chat("You made it to Round 2!", now);

		assertThat(game.ended()).isTrue();
		assertThat(game.won()).isFalse();
		assertThat(game.round()).isEqualTo(2);
		assertThat(game.durationMs()).isEqualTo(90_000L);
		// The round we died in counts as a split once the game is over.
		assertThat(game.splits()).containsExactly(60_000L, 30_000L);
	}

	@Test
	void difficultyIsReadFromWhereverHypixelShowsIt() {
		assertThat(game.difficulty()).isEqualTo("Normal");
		game.sidebar(List.of("Map: Dead End", "Hard Difficulty"), now);
		assertThat(game.difficulty()).isEqualTo("Hard");
	}

	@Test
	void powerUpsAndDoorsAreCounted() {
		game.title("Round 2", now);
		game.chat("Friend activated Insta Kill for 10s!", now);
		game.chat(ME + " activated Max Ammo!", now);
		game.chat(ME + " opened Power Station!", now);
		game.chat("Friend opened Alley!", now);
		game.actionBar("You have fully repaired this window!", now);

		JsonObject snap = game.snapshot(now, null);
		assertThat(snap.getAsJsonObject("powerUps").get("Insta Kill").getAsInt()).isEqualTo(1);
		assertThat(snap.getAsJsonArray("doors")).hasSize(1);
		assertThat(snap.get("windowsRepaired").getAsInt()).isEqualTo(1);
	}

	@Test
	void shotsFeedAccuracyPerWeaponAndRound() {
		game.title("Round 1", now);
		game.shot(new ShotTracker.Outcome(1, "Pistol", true, true));
		game.shot(new ShotTracker.Outcome(2, "Pistol", true, false));
		game.shot(new ShotTracker.Outcome(3, "Pistol", false, false));
		game.title("Round 2", now + 30_000);
		game.shot(new ShotTracker.Outcome(4, "Shotgun", false, false));

		JsonObject acc = game.snapshot(now, null).getAsJsonObject("accuracy");
		assertThat(acc.get("shots").getAsInt()).isEqualTo(4);
		assertThat(acc.get("hits").getAsInt()).isEqualTo(2);
		assertThat(acc.get("headshots").getAsInt()).isEqualTo(1);
		assertThat(acc.getAsJsonArray("byWeapon")).hasSize(2);
		assertThat(acc.getAsJsonArray("byRound")).hasSize(2);
	}

	@Test
	void formattingCodesAreIgnored() {
		game.title("§cRound 3§r", now);
		assertThat(game.round()).isEqualTo(3);
	}
}
