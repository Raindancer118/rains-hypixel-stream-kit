package de.raindancer118.streamkit.zombies.map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SightTest {
	// Minecraft's yaw 0 looks south (+z), 90 looks west (-x); pitch is positive looking down.
	@Test
	void whatIsInFrontOfTheCameraIsInView() {
		assertThat(Sight.inView(0, 0, 10, 0, 0, 70, 16 / 9.0)).isTrue();
		assertThat(Sight.inView(-10, 0, 0, 90, 0, 70, 16 / 9.0)).isTrue();
	}

	@Test
	void behindYouAndOffToTheSidesIsNot() {
		assertThat(Sight.inView(0, 0, -10, 0, 0, 70, 16 / 9.0)).isFalse();
		assertThat(Sight.inView(10, 0, 1, 0, 0, 70, 16 / 9.0)).isFalse();
	}

	@Test
	void theScreenIsWiderThanItIsTall() {
		// 50 degrees to the side: inside a 16:9 screen at 70 degrees FOV, outside a square one.
		double x = Math.tan(Math.toRadians(50)) * 10;
		assertThat(Sight.inView(-x, 0, 10, 0, 0, 70, 16 / 9.0)).isTrue();
		assertThat(Sight.inView(-x, 0, 10, 0, 0, 70, 1)).isFalse();
		assertThat(Sight.inView(0, 10, 3, 0, 0, 70, 16 / 9.0)).isFalse();
	}
}
