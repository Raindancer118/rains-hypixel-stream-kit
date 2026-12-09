package de.raindancer118.streamkit.zombies;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WeaponModelsTest {
	@Test
	void eachZombiesGunHasItsOwnModelWhileInAGame() {
		WeaponModels models = new WeaponModels();
		models.active(true);
		assertThat(models.modelFor("minecraft:wooden_hoe")).isEqualTo("rainsstreamkit:zombies/pistol");
		assertThat(models.modelFor("minecraft:diamond_pickaxe")).isEqualTo("rainsstreamkit:zombies/zombie_zapper");
		assertThat(models.modelFor("minecraft:flint_and_steel")).isEqualTo("rainsstreamkit:zombies/double_barrel");
		assertThat(models.modelFor("minecraft:shears")).isEqualTo("rainsstreamkit:zombies/elder_gun");
		assertThat(models.modelFor("minecraft:diamond_sword")).isNull();
		assertThat(WeaponModels.gun("minecraft:stone_shovel")).isEqualTo("rocket_launcher");
	}

	@Test
	void outsideZombiesAHoeIsAHoe() {
		WeaponModels models = new WeaponModels();
		assertThat(models.modelFor("minecraft:wooden_hoe")).isNull();
		models.active(true);
		models.active(false);
		assertThat(models.modelFor("minecraft:wooden_hoe")).isNull();
	}

	@Test
	void everyGunHasAModelFileShipped() {
		for (String model : WeaponModels.ALL) {
			String path = "/assets/rainsstreamkit/items/" + model.substring(model.indexOf(':') + 1) + ".json";
			assertThat(WeaponModels.class.getResource(path)).as(path).isNotNull();
		}
		assertThat(WeaponModels.ALL).hasSize(13);
	}
}
