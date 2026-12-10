package de.raindancer118.streamkit.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ConfigTest {
	@Test
	void everyGunFeatureIsOnByDefault() {
		Config c = new Config();
		assertThat(c.weaponModels).isTrue();
		assertThat(c.recoil).isTrue();
		assertThat(c.reloadTilt).isTrue();
		assertThat(c.casings).isTrue();
		assertThat(c.teammateCasings).isTrue();
		assertThat(c.gunSounds).isTrue();
		assertThat(c.reloadSounds).isTrue();
		assertThat(c.casingSounds).isTrue();
		assertThat(c.teammateGunSounds).isTrue();
		assertThat(c.gunVolume).isEqualTo(100);
		assertThat(c.casingVolume).isEqualTo(100);
		assertThat(c.casingScale).isEqualTo(1f);
	}

	@Test
	void anOlderFileWithoutTheGunSettingsGetsTheDefaults(@TempDir Path dir) throws Exception {
		Path file = dir.resolve("rainsstreamkit.json");
		Files.writeString(file, "{\"weaponModels\": false, \"gunSounds\": true}");
		Config c = Config.load(file);
		assertThat(c.weaponModels).isFalse();
		assertThat(c.casings).isTrue();
		assertThat(c.gunVolume).isEqualTo(100);
	}

	@Test
	void outOfRangeValuesAreClamped(@TempDir Path dir) throws Exception {
		Path file = dir.resolve("rainsstreamkit.json");
		Files.writeString(file, "{\"gunVolume\": 900, \"casingVolume\": -5, \"casingScale\": -3}");
		Config c = Config.load(file);
		assertThat(c.gunVolume).isEqualTo(200);
		assertThat(c.casingVolume).isEqualTo(0);
		assertThat(c.casingScale).isEqualTo(0.5f);
	}
}
