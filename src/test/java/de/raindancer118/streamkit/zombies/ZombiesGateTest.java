package de.raindancer118.streamkit.zombies;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ZombiesGateTest {
	@Test
	void hypixelIsRecognisedByItsAddressInAnySpelling() {
		assertThat(ZombiesGate.hypixel("mc.hypixel.net", null)).isTrue();
		assertThat(ZombiesGate.hypixel("hypixel.net", null)).isTrue();
		assertThat(ZombiesGate.hypixel("HYPIXEL.NET:25565", null)).isTrue();
		assertThat(ZombiesGate.hypixel("stuck.hypixel.net.", null)).isTrue();
		assertThat(ZombiesGate.hypixel(" mc.hypixel.net ", null)).isTrue();
	}

	@Test
	void hypixelIsRecognisedByItsBrandBehindAProxyAddress() {
		assertThat(ZombiesGate.hypixel("127.0.0.1:25566", "Hypixel BungeeCord (2026.12.1)")).isTrue();
	}

	@Test
	void otherServersAreNotHypixel() {
		assertThat(ZombiesGate.hypixel("hyadesmc.net", "Paper")).isFalse();
		assertThat(ZombiesGate.hypixel("nothypixel.net", null)).isFalse();
		assertThat(ZombiesGate.hypixel("hypixel.net.evil.example", null)).isFalse();
		assertThat(ZombiesGate.hypixel(null, null)).isFalse();
		assertThat(ZombiesGate.hypixel("", "")).isFalse();
	}

	@Test
	void onlyAZombiesGameOnHypixelCounts() {
		assertThat(ZombiesGate.zombiesGame(true, "ARCADE", "ZOMBIES_DEAD_END")).isTrue();
		assertThat(ZombiesGate.zombiesGame(true, "arcade", "zombies_alien_arcadium")).isTrue();
	}

	@Test
	void theSameLocationOffHypixelDoesNotCount() {
		assertThat(ZombiesGate.zombiesGame(false, "ARCADE", "ZOMBIES_DEAD_END")).isFalse();
	}

	@Test
	void lobbiesAndOtherGamesDoNotCount() {
		assertThat(ZombiesGate.zombiesGame(true, "ARCADE", null)).isFalse();
		assertThat(ZombiesGate.zombiesGame(true, "ARCADE", "LOBBY")).isFalse();
		assertThat(ZombiesGate.zombiesGame(true, "ARCADE", "HIDE_AND_SEEK_PARTY_POOPER")).isFalse();
		assertThat(ZombiesGate.zombiesGame(true, "BEDWARS", "ZOMBIES_DEAD_END")).isFalse();
		assertThat(ZombiesGate.zombiesGame(true, null, "ZOMBIES_DEAD_END")).isFalse();
	}
}
