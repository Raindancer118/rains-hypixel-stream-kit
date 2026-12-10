package de.raindancer118.streamkit.zombies;

import org.junit.jupiter.api.Test;

import java.io.StringReader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PortsTest {
	private static final String JSON = """
			{"pistol": {"port": [9.1, 10.6, 6.15], "translation": [3, 2, -2], "scale": [0.7, 0.7, 0.7]}}""";

	@Test
	void thePortIsMovedThroughTheFirstPersonDisplayTransform() {
		float[] p = Ports.read(new StringReader(JSON)).inHand("pistol", false);
		// translation / 16 + scale * (port / 16 - 0.5)
		assertThat(p[0]).isCloseTo(3 / 16f + 0.7f * (9.1f / 16 - 0.5f), within(1e-5f));
		assertThat(p[1]).isCloseTo(2 / 16f + 0.7f * (10.6f / 16 - 0.5f), within(1e-5f));
		assertThat(p[2]).isCloseTo(-2 / 16f + 0.7f * (6.15f / 16 - 0.5f), within(1e-5f));
	}

	@Test
	void inTheLeftHandTheGunSitsOnTheOtherSide() {
		Ports ports = Ports.read(new StringReader(JSON));
		assertThat(ports.inHand("pistol", true)[0]).isCloseTo(-3 / 16f + 0.7f * (9.1f / 16 - 0.5f), within(1e-5f));
	}

	@Test
	void gunsWithoutCasesHaveNoPort() {
		assertThat(Ports.read(new StringReader(JSON)).inHand("flamethrower", false)).isNull();
	}

	@Test
	void theShippedPortsCoverEveryGunThatThrowsCases() {
		Ports ports = Ports.load();
		for (String gun : new String[] {"pistol", "rifle", "shotgun", "double_barrel", "sniper"}) {
			assertThat(Casings.kind(gun)).as(gun).isNotNull();
			assertThat(ports.inHand(gun, false)).as(gun).isNotNull();
		}
	}

	@Test
	void theWorldPointKeepsItsPlaceOnScreenUnderTheWiderWorldFov() {
		float[] view = {0.2f, -0.1f, -0.5f};
		float[] world = Ports.toWorldFov(view, 70, 70);
		assertThat(world).containsExactly(0.2f, -0.1f, -0.5f);
		float[] wide = Ports.toWorldFov(view, 70, 110);
		float k = (float) (Math.tan(Math.toRadians(55)) / Math.tan(Math.toRadians(35)));
		assertThat(wide[0]).isCloseTo(0.2f * k, within(1e-5f));
		assertThat(wide[1]).isCloseTo(-0.1f * k, within(1e-5f));
		assertThat(wide[2]).isEqualTo(-0.5f);
	}

	@Test
	void theSlideRidesBackWithTheKick() {
		assertThat(Ports.slideBack(0, 0.6f)).isZero();
		assertThat(Ports.slideBack(0.6f, 0.6f)).isCloseTo(Ports.SLIDE_TRAVEL, within(1e-6f));
		assertThat(Ports.slideBack(0.3f, 0.6f)).isCloseTo(Ports.SLIDE_TRAVEL / 2, within(1e-6f));
		assertThat(Ports.slideBack(0.9f, 0.6f)).isCloseTo(Ports.SLIDE_TRAVEL, within(1e-6f));
	}
}
