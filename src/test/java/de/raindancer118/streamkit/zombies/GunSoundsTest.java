package de.raindancer118.streamkit.zombies;

import de.raindancer118.streamkit.zombies.GunSounds.Shooter;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GunSoundsTest {
	private static final float SHOT_PITCH = 2.4920635f;
	private static final float RELOAD_PITCH = 0.4920635f;

	@Test
	void theShotSoundBecomesTheGunOfWhoeverStandsThere() {
		List<Shooter> shooters = List.of(
				new Shooter("pistol", 0, 64, 0, true),
				new Shooter("shotgun", 10, 64, 0, false));

		GunSounds.Play mine = GunSounds.replace("minecraft:fireworks.largeblast", SHOT_PITCH, 0.2, 65.6, 0.1, shooters);
		assertThat(mine).isEqualTo(new GunSounds.Play("rainsstreamkit:gun.pistol", "pistol", true, true));

		GunSounds.Play theirs = GunSounds.replace("minecraft:fireworks.largeblast", SHOT_PITCH, 10, 65, 0.5, shooters);
		assertThat(theirs).isEqualTo(new GunSounds.Play("rainsstreamkit:gun.shotgun", "shotgun", false, true));
	}

	@Test
	void theLowGallopIsAReloadMatchedToTheKindOfGun() {
		assertThat(reload("pistol")).isEqualTo("rainsstreamkit:reload.mag");
		assertThat(reload("rifle")).isEqualTo("rainsstreamkit:reload.rifle");
		assertThat(reload("sniper")).isEqualTo("rainsstreamkit:reload.bolt");
		assertThat(reload("double_barrel")).isEqualTo("rainsstreamkit:reload.shells");
		assertThat(reload("zombie_soaker")).isEqualTo("rainsstreamkit:reload.click");
	}

	@Test
	void gunsWithoutAReloadSoundKeepHypixels() {
		List<Shooter> me = List.of(new Shooter("rocket_launcher", 0, 64, 0, true));
		assertThat(GunSounds.replace("minecraft:entity.horse.gallop", RELOAD_PITCH, 0, 64, 0, me)).isNull();
	}

	private static String reload(String gun) {
		GunSounds.Play play = GunSounds.replace("minecraft:entity.horse.gallop", RELOAD_PITCH, 0, 64, 0,
				List.of(new Shooter(gun, 0, 64, 0, true)));
		return play == null ? null : play.event();
	}

	@Test
	void soundsNobodyWithAGunIsNearStayAsTheyAre() {
		List<Shooter> far = List.of(new Shooter("pistol", 30, 64, 0, false));
		assertThat(GunSounds.replace("minecraft:fireworks.largeblast", SHOT_PITCH, 0, 64, 0, far)).isNull();
		assertThat(GunSounds.replace("minecraft:fireworks.largeblast", SHOT_PITCH, 0, 64, 0, List.of())).isNull();
	}

	@Test
	void otherSoundsAndARealHorseAreLeftAlone() {
		List<Shooter> me = List.of(new Shooter("pistol", 0, 64, 0, true));
		assertThat(GunSounds.replace("minecraft:entity.zombie.step", 1f, 0, 64, 0, me)).isNull();
		assertThat(GunSounds.replace("minecraft:entity.horse.gallop", 1f, 0, 64, 0, me)).isNull();
	}

	@Test
	void everyGunHasAShotSoundShipped() {
		for (String model : WeaponModels.ALL) {
			String gun = model.substring(model.indexOf('/') + 1);
			assertThat(GunSounds.SHOT_EVENTS).as(gun).contains("gun." + gun);
		}
	}
}
