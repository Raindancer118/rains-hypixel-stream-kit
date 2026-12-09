package de.raindancer118.streamkit.zombies;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Timings from a real Dead End game: the gold line lands in the same tick as the ammo drop, give or take one. */
class ShotTrackerTest {
	private final List<ShotTracker.Outcome> outcomes = new ArrayList<>();
	private ShotTracker tracker;
	private long tick;

	@BeforeEach
	void setUp() {
		tracker = new ShotTracker(outcomes::add);
		tick = 100;
	}

	private void step(int slot, String gun, int ammo) {
		tracker.tick(tick++, new ShotTracker.Sample(slot, gun, ammo));
	}

	private void settle() {
		for (int i = 0; i < ShotTracker.WINDOW_TICKS + 2; i++) {
			step(1, "Pistol", lastAmmo);
		}
	}

	private int lastAmmo;

	private void pistol(int ammo) {
		lastAmmo = ammo;
		step(1, "Pistol", ammo);
	}

	@Test
	void aDropOfTheTotalAmmoIsAShot() {
		pistol(300);
		pistol(299);
		settle();
		assertThat(outcomes).singleElement().satisfies(o -> {
			assertThat(o.weapon()).isEqualTo("Pistol");
			assertThat(o.hit()).isFalse();
		});
	}

	@Test
	void twoRoundsGoneInOneTickAreTwoShots() {
		pistol(150);
		pistol(148);
		settle();
		assertThat(outcomes).hasSize(2);
	}

	@Test
	void goldRightAfterTheShotIsAHitAndACriticalHitAHeadshot() {
		pistol(300);
		pistol(299);
		tracker.gold(tick, ShotTracker.gold("+15 Gold (Critical Hit)"));
		settle();
		assertThat(outcomes).singleElement().satisfies(o -> {
			assertThat(o.hit()).isTrue();
			assertThat(o.headshot()).isTrue();
		});
	}

	@Test
	void goldArrivingATickBeforeTheAmmoDropStillCounts() {
		pistol(300);
		tracker.gold(tick, ShotTracker.gold("+7 Gold"));
		pistol(299);
		settle();
		assertThat(outcomes).singleElement().satisfies(o -> {
			assertThat(o.hit()).isTrue();
			assertThat(o.headshot()).isFalse();
		});
	}

	@Test
	void goldWithoutAShotIsWindowRepairOrTheKnife() {
		pistol(300);
		tracker.gold(tick, ShotTracker.gold("+10 Gold"));
		settle();
		pistol(299);
		settle();
		assertThat(outcomes).singleElement().satisfies(o -> assertThat(o.hit()).isFalse());
	}

	@Test
	void severalGoldLinesForOneShotAreOneHit() {
		pistol(300);
		pistol(299);
		tracker.gold(tick, ShotTracker.gold("+7 Gold"));
		tracker.gold(tick, ShotTracker.gold("+7 Gold"));
		settle();
		assertThat(outcomes).singleElement().satisfies(o -> assertThat(o.hit()).isTrue());
	}

	@Test
	void reloadSwitchAndMaxAmmoAreNotShots() {
		pistol(296);
		step(2, "Rifle", 150);
		step(1, "Pistol", 296);
		pistol(300);
		settle();
		assertThat(outcomes).isEmpty();
	}

	@Test
	void onlyTheGoldLinesOfHitsCount() {
		assertThat(ShotTracker.gold("+7 Gold")).isEqualTo(ShotTracker.Gold.HIT);
		assertThat(ShotTracker.gold("+10 Gold (Critical Hit)")).isEqualTo(ShotTracker.Gold.HEADSHOT);
		assertThat(ShotTracker.gold("+324 coins! (Triple Coins + EXP, Wosmus's Network Booster)")).isNull();
		assertThat(ShotTracker.gold("CJFRMWOO activated Max Ammo!")).isNull();
	}
}
