package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BoardsTest {
	private static JsonObject game(String extra) {
		return JsonParser.parseString("""
				{"map":"Bad Blood","difficulty":"Hard","round":18,"started":true,"ended":false,"won":false,"newBest":true,
				 "player":"Raindancer118","elapsedMs":1094300,"zeroEpochMs":1000,"roundStartEpochMs":900000,
				 "splits":[{"round":16,"ms":128900,"cumulativeMs":925100,"deltaMs":-6100},
				           {"round":17,"ms":145800,"cumulativeMs":1070900,"deltaMs":8700}],
				 "pb":{"bestRound":17},
				 "gold":{"earned":18450,"spent":16900},
				 "accuracy":{"shots":1000,"hits":710,"headshots":213,"byWeapon":[
				   {"name":"Pistol","shots":200,"hits":120,"headshots":61},
				   {"name":"Rainbow Rifle","shots":540,"hits":401,"headshots":141},
				   {"name":"Zombie Zapper","shots":5,"hits":5,"headshots":0}]},
				 "survival":{"downs":2,"revivesGiven":5,"revivesReceived":1},
				 "luckyChest":[{"item":"Shotgun","round":3},{"item":"Zombie Zapper","round":9}]
				 %s}
				""".formatted(extra)).getAsJsonObject();
	}

	private static List<String> keys(Boards.Board board) {
		return board.lines().stream().map(Boards.Line::key).toList();
	}

	@Test
	void liveStatsReadLikeASidebarWithATickingClock() {
		Boards.Board board = Boards.stats(game(""), Set.of());
		assertThat(board.title()).isEqualTo("§eBad Blood");
		assertThat(board.lines()).contains(
				new Boards.Line("round", "§7Round", "§c18"),
				new Boards.Line("time", "§7Time", "§f{game}"),
				new Boards.Line("split", "§7Last round", "§c+8.7"),
				new Boards.Line("accuracy", "§7Accuracy", "§f71%"),
				new Boards.Line("headshots", "§7Headshots", "§f30%"),
				new Boards.Line("gold", "§7Gold", "§618,450"),
				new Boards.Line("downs", "§7Downs", "§c2"),
				new Boards.Line("revives", "§7Revives", "§a5"),
				new Boards.Line("best", "§8Best: Round 17", ""));
	}

	@Test
	void hiddenLinesGoAndNoDoubleGapIsLeft() {
		Boards.Board board = Boards.stats(game(""), Set.of("accuracy", "headshots", "gold", "downs", "revives", "best"));
		assertThat(keys(board)).containsExactly("round", "time", "split");
	}

	@Test
	void aFinishedGameShowsItsFinalTime() {
		Boards.Board board = Boards.stats(game(",\"ended\":true,\"endEpochMs\":1095300"), Set.of());
		assertThat(board.lines()).contains(new Boards.Line("time", "§7Time", "§f18:14.3"));
	}

	@Test
	void splitsShowTheGapToTheBestAndTheRunningRound() {
		Boards.Board board = Boards.splits(game(""), 8);
		assertThat(board.lines()).contains(
				new Boards.Line("r16", "§7R16", "§f2:08.9 §a-6.1"),
				new Boards.Line("r17", "§7R17", "§f2:25.8 §c+8.7"),
				new Boards.Line("now", "§eR18", "§e{round}"),
				new Boards.Line("total", "§7Total", "§f{game}"));
	}

	@Test
	void gunsAreSortedByShotsWithAccuracyAndHeadshots() {
		Boards.Board board = Boards.weapons(game(""));
		assertThat(board.lines()).first().isEqualTo(new Boards.Line("gun0", "§bRainbow Rifle", "§f74% §835% hs"));
		assertThat(keys(board)).hasSize(3);
	}

	@Test
	void theRecapIsAnItemTooltipWithARarity() {
		List<String> tip = Boards.tooltip(game(",\"ended\":true,\"endEpochMs\":1095300"));
		assertThat(tip.getFirst()).isEqualTo("§5Bad Blood Run");
		assertThat(tip).contains(
				"§8Hard · Round 18 · 18:14",
				"§7Accuracy: §a71%",
				"§7Gold earned: §618,450",
				"§7Downs: §c2 §7Revives: §a5",
				"§7Best gun: §bRainbow Rifle §8(74%)",
				"§7Slowest round: §fR17 §82:25.8",
				"§7Lucky Chest: §dZombie Zapper",
				"§eNew personal best");
		assertThat(tip.getLast()).isEqualTo("§5§lEPIC RUN");
	}

	@Test
	void rarityGrowsWithTheRoundAndAWinIsLegendary() {
		assertThat(Boards.rarity(game(",\"round\":3"))).isEqualTo(Boards.Rarity.COMMON);
		assertThat(Boards.rarity(game(",\"round\":10"))).isEqualTo(Boards.Rarity.UNCOMMON);
		assertThat(Boards.rarity(game(",\"round\":15"))).isEqualTo(Boards.Rarity.RARE);
		assertThat(Boards.rarity(game(",\"round\":30,\"won\":true"))).isEqualTo(Boards.Rarity.LEGENDARY);
		assertThat(Boards.rarity(game(",\"round\":30,\"won\":true,\"difficulty\":\"RIP\""))).isEqualTo(Boards.Rarity.MYTHIC);
	}

	@Test
	void theBestGunNeedsEnoughShotsToCount() {
		List<String> tip = Boards.tooltip(game(""));
		assertThat(tip).noneMatch(l -> l.contains("Zombie Zapper §8(100%)"));
	}

	@Test
	void placeholdersTickFromTheEpochStamps() {
		JsonObject z = game("");
		assertThat(Boards.fill("§f{game} {round}", z, 1000 + 61_500)).isEqualTo("§f1:01.5 -");
		assertThat(Boards.fill("{round}", z, 900_000 + 5_000)).isEqualTo("0:05.0");
	}

	@Test
	void sessionBoardCountsTonight() {
		JsonObject s = JsonParser.parseString("""
				{"games":4,"bestRound":23,"bestMap":"Dead End","shots":100,"hits":50,"headshots":10,
				 "gold":61200,"revives":14,"downs":3,"clips":6}""").getAsJsonObject();
		Boards.Board board = Boards.session(s);
		assertThat(board.lines()).contains(
				new Boards.Line("games", "§7Games", "§f4"),
				new Boards.Line("best", "§7Best", "§cR23 §8Dead End"),
				new Boards.Line("accuracy", "§7Accuracy", "§f50%"),
				new Boards.Line("clips", "§7Clips", "§f6"));
	}

	@Test
	void formattingIsRemovedForPlainWidthChecks() {
		assertThat(Boards.strip("§5§lEPIC §7RUN")).isEqualTo("EPIC RUN");
	}
}
