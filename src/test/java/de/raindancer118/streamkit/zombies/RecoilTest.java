package de.raindancer118.streamkit.zombies;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RecoilTest {
	@Test
	void restsAtZero() {
		assertThat(new Recoil().kick(0.5f)).isZero();
	}

	@Test
	void kicksBackAtOnceAndSettlesOverAFewTicks() {
		Recoil recoil = new Recoil();
		recoil.fire("pistol");
		float peak = recoil.kick(1f);
		assertThat(peak).isGreaterThan(0.5f);
		float last = peak;
		for (int t = 0; t < Recoil.SETTLE_TICKS; t++) {
			recoil.tick();
			float now = recoil.kick(0f);
			assertThat(now).isLessThanOrEqualTo(last);
			last = now;
		}
		assertThat(last).isCloseTo(0f, within(0.001f));
	}

	@Test
	void bigGunsKickHarderThanSmallOnes() {
		Recoil pistol = new Recoil();
		pistol.fire("pistol");
		Recoil rocket = new Recoil();
		rocket.fire("rocket_launcher");
		assertThat(rocket.kick(1f)).isGreaterThan(pistol.kick(1f));
	}
}
