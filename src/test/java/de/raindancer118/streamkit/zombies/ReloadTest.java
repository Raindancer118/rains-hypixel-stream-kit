package de.raindancer118.streamkit.zombies;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ReloadTest {
	@Test
	void restsWhileTheBarIsFull() {
		Reload r = new Reload();
		r.tick(0, 0, 100);
		r.tick(0, 0, 100);
		assertThat(r.tilt(1)).isZero();
		assertThat(r.progress()).isNegative();
	}

	@Test
	void tiltsInOverFourTicksAndBackOutWhenDone() {
		Reload r = new Reload();
		r.tick(0, 0, 100);
		r.tick(0, 80, 100);
		assertThat(r.tilt(1)).isStrictlyBetween(0f, 1f);
		for (int i = 0; i < 4; i++) {
			r.tick(0, 80 - i * 10, 100);
		}
		assertThat(r.tilt(1)).isEqualTo(1f);
		r.tick(0, 0, 100);
		assertThat(r.tilt(0)).isEqualTo(1f);
		for (int i = 0; i < 4; i++) {
			r.tick(0, 0, 100);
		}
		assertThat(r.tilt(1)).isZero();
	}

	@Test
	void progressFollowsTheBarRefilling() {
		Reload r = new Reload();
		r.tick(0, 90, 100);
		assertThat(r.progress()).isZero();
		r.tick(0, 45, 100);
		assertThat(r.progress()).isCloseTo(0.5f, within(1e-4f));
	}

	@Test
	void aBarThatGrowsGivesNoProgressButStillTilts() {
		Reload r = new Reload();
		r.tick(0, 10, 100);
		r.tick(0, 50, 100);
		assertThat(r.progress()).isNegative();
		assertThat(r.tilt(1)).isPositive();
	}

	@Test
	void switchingGunsDropsTheReloadAtOnce() {
		Reload r = new Reload();
		for (int i = 0; i < 6; i++) {
			r.tick(0, 50, 100);
		}
		r.tick(1, 0, 100);
		assertThat(r.tilt(1)).isZero();
		assertThat(r.progress()).isNegative();
	}

	@Test
	void itemsWithoutDurabilityNeverReload() {
		Reload r = new Reload();
		r.tick(0, 0, 0);
		r.tick(0, 3, 0);
		assertThat(r.tilt(1)).isZero();
	}
}
