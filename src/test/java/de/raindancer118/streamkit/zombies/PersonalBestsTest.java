package de.raindancer118.streamkit.zombies;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class PersonalBestsTest {
	@TempDir
	Path dir;

	@Test
	void furtherBeatsFasterAndFasterBreaksTies() {
		PersonalBests bests = new PersonalBests(dir.resolve("bests.json"));
		assertThat(bests.offer("Dead End", "Normal", 10, 600_000, false, new long[]{-1, 0, 30_000})).isTrue();
		assertThat(bests.offer("Dead End", "Normal", 8, 100_000, false, new long[]{-1, 0})).isFalse();
		assertThat(bests.offer("Dead End", "Normal", 10, 500_000, false, new long[]{-1, 0, 20_000})).isTrue();
		assertThat(bests.offer("Dead End", "Normal", 10, 550_000, false, new long[]{-1, 0})).isFalse();
		// Another difficulty is another category.
		assertThat(bests.offer("Dead End", "Hard", 3, 90_000, false, new long[]{-1, 0})).isTrue();

		PersonalBests.Run run = bests.get("Dead End", "Normal");
		assertThat(run.bestRound()).isEqualTo(10);
		assertThat(run.reachedAt(2)).isEqualTo(20_000);
		assertThat(run.reachedAt(5)).isEqualTo(-1);
	}

	@Test
	void aWinBeatsALossAtTheSameRound() {
		PersonalBests bests = new PersonalBests(dir.resolve("bests.json"));
		bests.offer("Bad Blood", "Normal", 30, 1_000_000, false, new long[0]);
		assertThat(bests.offer("Bad Blood", "Normal", 30, 2_000_000, true, new long[0])).isTrue();
	}

	@Test
	void survivesARestart() {
		Path file = dir.resolve("bests.json");
		new PersonalBests(file).offer("Prison", "RIP", 12, 700_000, false, new long[]{-1, 0, 41_000});
		PersonalBests.Run run = new PersonalBests(file).get("Prison", "RIP");
		assertThat(run.bestRound()).isEqualTo(12);
		assertThat(run.reachedAt(2)).isEqualTo(41_000);
	}

	@Test
	void aBrokenFileStartsEmptyInsteadOfCrashing() throws Exception {
		Path file = dir.resolve("bests.json");
		java.nio.file.Files.writeString(file, "{not json");
		assertThat(new PersonalBests(file).get("Prison", "RIP")).isNull();
	}
}
