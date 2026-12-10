package de.raindancer118.streamkit.zombies;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PumpTest {
	@Test
	void thePumpRestsUntilShortlyAfterTheShotThenRacksBackAndHome() {
		Pump pump = new Pump();
		assertThat(pump.back(100, 0)).isZero();
		pump.fired(100);
		assertThat(pump.back(100, 0)).isZero();
		assertThat(pump.back(100 + Pump.START, 0)).isZero();
		assertThat(pump.back(100 + Pump.START + 1, 0)).isBetween(0.01f, 0.99f);
		assertThat(pump.back(100 + Pump.EJECT, 0)).isEqualTo(1f);
		assertThat(pump.back(100 + Pump.EJECT + 1, 0)).isBetween(0.01f, 0.99f);
		assertThat(pump.back(100 + Pump.HOME, 0)).isZero();
		assertThat(pump.back(100 + Pump.HOME + 20, 0)).isZero();
	}

	@Test
	void thePartialTickMovesThePumpSmoothly() {
		Pump pump = new Pump();
		pump.fired(100);
		float a = pump.back(100 + Pump.START, 0.5f);
		float b = pump.back(100 + Pump.START + 1, 0f);
		assertThat(a).isGreaterThan(0).isLessThan(b);
	}

	@Test
	void theSpentShellComesOutWhenThePumpIsRackedBack() {
		Pump pump = new Pump();
		pump.racked(7, "shotgun", 100, true, true);
		assertThat(pump.due(100 + Pump.EJECT - 1)).isEmpty();
		assertThat(pump.due(100 + Pump.EJECT)).extracting(Pump.Shell::shooter).containsExactly(7);
		assertThat(pump.due(100 + Pump.EJECT + 5)).isEmpty();
	}

	@Test
	void everyShooterGetsTheirOwnShell() {
		Pump pump = new Pump();
		pump.racked(7, "shotgun", 100, true, true);
		pump.racked(8, "shotgun", 102, true, true);
		assertThat(pump.due(100 + Pump.EJECT)).extracting(Pump.Shell::shooter).containsExactly(7);
		assertThat(pump.due(102 + Pump.EJECT)).extracting(Pump.Shell::shooter).containsExactly(8);
	}

	@Test
	void theRackIsHeardWhenThePumpStartsBack() {
		Pump pump = new Pump();
		pump.racked(7, "shotgun", 100, true, true);
		assertThat(pump.starting(100 + Pump.START - 1)).isEmpty();
		assertThat(pump.starting(100 + Pump.START)).extracting(Pump.Shell::shooter).containsExactly(7);
		assertThat(pump.starting(100 + Pump.START + 1)).isEmpty();
	}

	@Test
	void withCasingsOffThePumpIsStillHeardAndWithSoundsOffTheShellStillFlies() {
		Pump pump = new Pump();
		pump.racked(7, "shotgun", 100, false, true);
		pump.racked(8, "shotgun", 100, true, false);
		assertThat(pump.starting(100 + Pump.START)).extracting(Pump.Shell::shooter).containsExactly(7);
		assertThat(pump.due(100 + Pump.EJECT)).extracting(Pump.Shell::shooter).containsExactly(8);
	}

	@Test
	void theRackMatchesTheRecording() {
		// the 870 recording hits the rear stop 3 ticks after it starts and the front stop 7 ticks after
		assertThat(Pump.EJECT - Pump.START).isEqualTo(3);
		assertThat(Pump.HOME - Pump.START).isEqualTo(7);
	}

	@Test
	void leavingTheGameDropsShellsStillInTheChamber() {
		Pump pump = new Pump();
		pump.racked(7, "shotgun", 100, true, true);
		pump.fired(100);
		pump.clear();
		assertThat(pump.due(200)).isEmpty();
		assertThat(pump.starting(200)).isEmpty();
		assertThat(pump.back(100 + Pump.EJECT, 0)).isZero();
	}

	@Test
	void onlyThePumpActionIsRacked() {
		assertThat(Pump.pumped("shotgun")).isTrue();
		assertThat(Pump.pumped("double_barrel")).isFalse();
		assertThat(Pump.pumped("rifle")).isFalse();
	}
}
