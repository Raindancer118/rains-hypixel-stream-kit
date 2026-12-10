package de.raindancer118.streamkit.zombies;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class CasingsTest {
	/** A flat floor whose top is at y = 64. */
	private static final Casings.World FLOOR = (x, y, z) -> y < 64 ? 64 : Double.NaN;

	@Test
	void gunsWithoutCartridgesEjectNothing() {
		assertThat(Casings.kind("pistol")).isEqualTo(Casings.Kind.PISTOL);
		assertThat(Casings.kind("rifle")).isEqualTo(Casings.Kind.RIFLE);
		assertThat(Casings.kind("sniper")).isEqualTo(Casings.Kind.SNIPER);
		assertThat(Casings.kind("shotgun")).isEqualTo(Casings.Kind.SHELL);
		assertThat(Casings.kind("double_barrel")).isEqualTo(Casings.Kind.SHELL);
		assertThat(Casings.kind("flamethrower")).isNull();
		assertThat(Casings.kind("rocket_launcher")).isNull();
		assertThat(Casings.kind("zombie_zapper")).isNull();
	}

	@Test
	void aCasingFliesOutFallsBouncesAndComesToRestOnTheFloor() {
		Casings casings = new Casings();
		List<Casings.Kind> tinks = new ArrayList<>();
		casings.eject(Casings.Kind.RIFLE, 0, 65.5, 0, 0.12, 0.16, 0, 0f, 7);
		for (int t = 0; t < 60; t++) {
			casings.tick(FLOOR, (kind, x, y, z, strength) -> tinks.add(kind));
		}
		Casings.Casing c = casings.all().getFirst();
		assertThat(c.x).isGreaterThan(0.3);
		assertThat(c.y).isCloseTo(64 + Casings.Kind.RIFLE.halfThickness, within(0.001));
		assertThat(c.resting()).isTrue();
		// the first hit always tinks, and it bounces at most a few times
		assertThat(tinks).isNotEmpty().hasSizeLessThanOrEqualTo(3);
	}

	@Test
	void aBiggerCasingRestsHigherOnTheFloor() {
		Casings casings = new Casings();
		casings.eject(Casings.Kind.SHELL, 0, 65, 0, 0, 0, 0, 0f, 2, 2f);
		for (int t = 0; t < 60; t++) {
			casings.tick(FLOOR, Casings.Sink.NONE);
		}
		Casings.Casing c = casings.all().getFirst();
		assertThat(c.scale).isEqualTo(2f);
		assertThat(c.y).isCloseTo(64 + 2 * Casings.Kind.SHELL.halfThickness, within(0.001));
	}

	@Test
	void aRestingCasingLiesFlat() {
		Casings casings = new Casings();
		casings.eject(Casings.Kind.PISTOL, 0, 65, 0, 0.1, 0.1, 0, 0f, 3);
		for (int t = 0; t < 60; t++) {
			casings.tick(FLOOR, Casings.Sink.NONE);
		}
		float tumble = casings.all().getFirst().tumble % 180f;
		assertThat(Math.min(Math.abs(tumble), 180f - Math.abs(tumble))).isLessThan(0.01f);
	}

	@Test
	void casingsDisappearAfterTheirTimeAndNeverPileUpBeyondTheCap() {
		Casings casings = new Casings();
		for (int i = 0; i < Casings.MAX + 10; i++) {
			casings.eject(Casings.Kind.PISTOL, 0, 65, 0, 0, 0, 0, 0f, i);
		}
		assertThat(casings.all()).hasSize(Casings.MAX);
		for (int t = 0; t <= Casings.LIFETIME; t++) {
			casings.tick(FLOOR, Casings.Sink.NONE);
		}
		assertThat(casings.all()).isEmpty();
	}

	@Test
	void aWallStopsACasingInsteadOfLettingItThrough() {
		// a wall filling x >= 1 from the floor up
		Casings.World room = (x, y, z) -> y < 64 ? 64 : x >= 1 ? 70 : Double.NaN;
		Casings casings = new Casings();
		casings.eject(Casings.Kind.PISTOL, 0.5, 65, 0, 0.4, 0.05, 0, 0f, 1);
		for (int t = 0; t < 60; t++) {
			casings.tick(room, Casings.Sink.NONE);
		}
		assertThat(casings.all().getFirst().x).isLessThan(1);
	}
}
