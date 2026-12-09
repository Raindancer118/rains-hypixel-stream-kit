package de.raindancer118.streamkit.zombies;

import de.raindancer118.streamkit.zombies.ShotTracker.Box;
import de.raindancer118.streamkit.zombies.ShotTracker.Sample;
import de.raindancer118.streamkit.zombies.ShotTracker.Vec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ShotTrackerTest {
	private static final Vec EYE = new Vec(0, 1.62, 0);
	private static final Vec NORTH = new Vec(0, 0, -1);
	/** Down at the chest: level aim at a zombie on the same floor is already at head height. */
	private static final Vec BODY = new Vec(0, -0.08, -1);
	/** A zombie ten blocks north: 0.6 wide, 1.95 tall, feet at y=0. */
	private static final Box ZOMBIE = new Box(-0.3, 0, -10.3, 0.3, 1.95, -9.7);

	private final List<ShotTracker.Outcome> outcomes = new ArrayList<>();
	private ShotTracker tracker;
	private long tick;

	@BeforeEach
	void setUp() {
		tracker = new ShotTracker(outcomes::add);
		tick = 100;
		step(false, 10, 64, NORTH);
	}

	private void step(boolean use, int count, int xp, Vec look) {
		tracker.tick(tick++, new Sample(2, "Pistol", count, xp, use, EYE, look));
	}

	private void settle() {
		for (int i = 0; i < 20; i++) {
			// Holding nothing: no ammo to compare, so no shots.
			tracker.tick(tick++, new Sample(-1, "", 0, 0, false, EYE, NORTH));
		}
	}

	@Test
	void anAmmoDropAimedAtAZombieThatGetsHurtIsAHit() {
		step(true, 10, 64, BODY);
		step(false, 9, 64, BODY);
		tracker.hurt(tick, 7, ZOMBIE);
		settle();

		assertThat(outcomes).singleElement().satisfies(o -> {
			assertThat(o.hit()).isTrue();
			assertThat(o.headshot()).isFalse();
			assertThat(o.weapon()).isEqualTo("Pistol");
		});
	}

	@Test
	void aimingAtTheTopQuarterIsAHeadshot() {
		// From eye height to y≈1.8 at ten blocks: slightly upward.
		Vec up = new Vec(0, 0.018, -1);
		step(true, 10, 64, up);
		step(false, 9, 64, up);
		tracker.hurt(tick, 7, ZOMBIE);
		settle();

		assertThat(outcomes).singleElement().satisfies(o -> assertThat(o.headshot()).isTrue());
	}

	@Test
	void noHurtMeansAMiss() {
		step(true, 10, 64, NORTH);
		step(false, 9, 64, NORTH);
		settle();
		assertThat(outcomes).singleElement().satisfies(o -> assertThat(o.hit()).isFalse());
	}

	@Test
	void aZombieHurtOffTheLineOfFireIsNotOurs() {
		step(true, 10, 64, NORTH);
		step(false, 9, 64, NORTH);
		tracker.hurt(tick, 8, new Box(4.7, 0, -10.3, 5.3, 1.95, -9.7));
		settle();
		assertThat(outcomes).singleElement().satisfies(o -> assertThat(o.hit()).isFalse());
	}

	@Test
	void theAimAtTheClickCountsNotWhereWeLookWhenTheServerAnswers() {
		step(true, 10, 64, NORTH);
		// Flicked away before the ammo update arrived.
		step(false, 10, 64, new Vec(1, 0, 0));
		step(false, 9, 64, new Vec(1, 0, 0));
		tracker.hurt(tick, 7, ZOMBIE);
		settle();
		assertThat(outcomes).singleElement().satisfies(o -> assertThat(o.hit()).isTrue());
	}

	@Test
	void clipAndReserveDroppingTogetherIsOneShot() {
		step(true, 10, 64, NORTH);
		step(false, 9, 63, NORTH);
		settle();
		assertThat(outcomes).hasSize(1);
	}

	@Test
	void reloadingAndSwappingAreNotShots() {
		step(false, 10, 64, NORTH);
		// Reload: the clip refills.
		step(false, 12, 60, NORTH);
		// Swap to another slot with less ammo.
		tracker.tick(tick++, new Sample(3, "Shotgun", 2, 30, false, EYE, NORTH));
		settle();
		assertThat(outcomes).isEmpty();
	}

	@Test
	void theSameHurtCannotExplainTwoShots() {
		step(true, 10, 64, NORTH);
		step(true, 9, 64, NORTH);
		step(true, 8, 64, NORTH);
		tracker.hurt(tick, 7, ZOMBIE);
		settle();
		assertThat(outcomes).hasSize(2);
		assertThat(outcomes.stream().filter(ShotTracker.Outcome::hit)).hasSize(1);
	}

	@Test
	void rayBoxGeometry() {
		assertThat(ShotTracker.entry(EYE, NORTH, ZOMBIE)).isNotNull();
		assertThat(ShotTracker.entry(EYE, new Vec(0, 0, 1), ZOMBIE)).isNull();
		assertThat(ShotTracker.entry(EYE, new Vec(0, 1, 0), ZOMBIE)).isNull();
	}
}
