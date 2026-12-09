package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DetailsTest {
	private static final JsonObject GAME = JsonParser.parseString("""
			{"map":"Dead End","difficulty":"Normal","round":3,"ended":true,"won":false,"elapsedMs":95000,
			 "splits":[{"round":1,"ms":30000,"cumulativeMs":0},{"round":2,"ms":35000,"cumulativeMs":30000,"deltaMs":-2000}],
			 "gold":{"earned":1500,"spent":1200,"earnedBy":{"Kills":1000,"Window":500},"spentBy":{"Doors":750,"Weapons & perks":450}},
			 "accuracy":{"shots":10,"hits":6,"headshots":3,"byWeapon":[{"name":"Pistol","shots":10,"hits":6,"headshots":3}]},
			 "survival":{"downs":1,"revivesGiven":2,"revivesReceived":1,"downedMs":12000,"damageTaken":31.5,"minHealth":3,"knockedBy":{"Zombie":1}},
			 "powerUps":{"Max Ammo":2},
			 "luckyChest":[{"item":"Shotgun","round":2}],
			 "doors":[{"name":"Alley","round":1,"atMs":20000}],
			 "windowsRepaired":7}""").getAsJsonObject();

	private static Boards.Board section(List<Boards.Board> all, String title) {
		return all.stream().filter(b -> b.title().equals(title)).findFirst().orElseThrow();
	}

	@Test
	void everyRoundIsListedWithItsTotalAndGap() {
		Boards.Board rounds = section(Details.of(GAME), "§eRounds");
		assertThat(rounds.lines()).containsExactly(
				new Boards.Line("r1", "§7R1", "§f0:30.0 §80:00.0"),
				new Boards.Line("r2", "§7R2", "§f0:35.0 §80:30.0 §a-2.0"));
	}

	@Test
	void goldIsSplitByWhereItCameFromAndWentTo() {
		Boards.Board gold = section(Details.of(GAME), "§eGold");
		assertThat(gold.lines()).contains(
				new Boards.Line("earned", "§7Earned", "§61,500"),
				new Boards.Line("in:Kills", "§8  Kills", "§71,000"),
				new Boards.Line("spent", "§7Spent", "§61,200"),
				new Boards.Line("out:Doors", "§8  Doors", "§7750"));
	}

	@Test
	void survivalAndTheSmallThingsAreThere() {
		List<Boards.Board> all = Details.of(GAME);
		assertThat(section(all, "§eSurvival").lines()).contains(
				new Boards.Line("down", "§7Time down", "§f0:12.0"),
				new Boards.Line("knocked:Zombie", "§8  Knocked by Zombie", "§71"),
				new Boards.Line("damage", "§7Damage taken", "§f31.5"));
		assertThat(section(all, "§eGame").lines()).contains(
				new Boards.Line("windows", "§7Windows repaired", "§f7"),
				new Boards.Line("power:Max Ammo", "§7Max Ammo", "§f2"),
				new Boards.Line("chest0", "§7Lucky Chest R2", "§dShotgun"),
				new Boards.Line("door0", "§7Opened Alley", "§8R1 0:20.0"));
	}

	@Test
	void anEmptyGameHasNoEmptySections() {
		JsonObject empty = JsonParser.parseString("""
				{"map":"Prison","difficulty":"Normal","round":1,"elapsedMs":0}""").getAsJsonObject();
		assertThat(Details.of(empty)).allSatisfy(b -> assertThat(b.lines()).isNotEmpty());
	}
}
