package de.raindancer118.streamkit.zombies;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RocketsTest {
	private static final int HOLDER = 42;

	@Test
	void aLoadedLauncherShowsItsRocket() {
		Rockets rockets = new Rockets();
		assertThat(rockets.loaded(HOLDER, 0, 100)).isEqualTo(1f);
	}

	@Test
	void theRocketLeavesWithTheShotAndTheTubeStaysEmptyUntilHypixelShowsTheReload() {
		Rockets rockets = new Rockets();
		rockets.fired(HOLDER, 100);
		assertThat(rockets.loaded(HOLDER, 0, 101)).isZero();
		// the reload runs the durability bar down from full: empty until the new rocket slides in near the end
		assertThat(rockets.loaded(HOLDER, 60, 103)).isZero();
		assertThat(rockets.loaded(HOLDER, 40, 110)).isZero();
		assertThat(rockets.loaded(HOLDER, 24, 120)).isBetween(0.01f, 0.99f);
		assertThat(rockets.loaded(HOLDER, 15, 125)).isEqualTo(1f);
		assertThat(rockets.loaded(HOLDER, 0, 130)).isEqualTo(1f);
	}

	@Test
	void withRoundsLeftInTheClipTheNextRocketShowsAfterAMoment() {
		Rockets rockets = new Rockets();
		rockets.fired(HOLDER, 100);
		assertThat(rockets.loaded(HOLDER, 0, 100 + Rockets.GRACE - 1)).isZero();
		assertThat(rockets.loaded(HOLDER, 0, 100 + Rockets.GRACE)).isEqualTo(1f);
	}

	@Test
	void aReloadWithoutASeenShotStillEmptiesTheTube() {
		Rockets rockets = new Rockets();
		assertThat(rockets.loaded(HOLDER, 50, 100)).isZero();
	}

	@Test
	void eachHolderHasItsOwnTube() {
		Rockets rockets = new Rockets();
		rockets.fired(HOLDER, 100);
		assertThat(rockets.loaded(7, 0, 101)).isEqualTo(1f);
	}

	@Test
	void aFiredRocketFliesStraightAndIsGoneWhenItHitsSomething() {
		Rockets rockets = new Rockets();
		rockets.launch(0, 65, 0, 0, 0, -1.5, 180, 0);
		assertThat(rockets.flights()).hasSize(1);
		Rockets.Flight f = rockets.flights().getFirst();
		rockets.tick((x, y, z) -> z < -10);
		assertThat(f.z).isCloseTo(-1.5, within(1e-9));
		assertThat(f.zo).isZero();
		for (int i = 0; i < 10 && !rockets.flights().isEmpty(); i++) {
			rockets.tick((x, y, z) -> z < -10);
		}
		assertThat(rockets.flights()).isEmpty();
	}

	@Test
	void aRocketThatHitsNothingIsGoneAfterItsFlight() {
		Rockets rockets = new Rockets();
		rockets.launch(0, 65, 0, 0, 0, -1.5, 180, 0);
		for (int i = 0; i < Rockets.FLIGHT; i++) {
			rockets.tick((x, y, z) -> false);
		}
		assertThat(rockets.flights()).isEmpty();
	}

	@Test
	void theRoundInTheReloadSitsExactlyWhereTheLaunchersRocketIs() throws Exception {
		Path models = Path.of("src/main/resources/assets/rainsstreamkit/models/item/zombies");
		String round = Files.readString(models.resolve("rocket_launcher_round.json"));
		String empty = Files.readString(models.resolve("rocket_launcher_empty.json"));
		assertThat(round).contains("\"warhead\"").doesNotContain("\"rear heat guard\"");
		assertThat(empty).contains("\"rear heat guard\"").doesNotContain("\"warhead\"");
		assertThat(Files.readString(models.resolve("rocket_launcher.json"))).contains("\"warhead\"", "\"rear heat guard\"");
	}
}
