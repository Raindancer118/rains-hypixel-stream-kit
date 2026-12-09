package de.raindancer118.streamkit.mc;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The sidebar as the player sees it, top to bottom, as plain lines. */
public final class Sidebar {
	private Sidebar() {
	}

	public static List<String> read(ClientLevel level) {
		Scoreboard board = level.getScoreboard();
		Objective objective = board.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (objective == null) {
			return List.of();
		}
		List<PlayerScoreEntry> entries = new ArrayList<>(board.listPlayerScores(objective));
		entries.removeIf(PlayerScoreEntry::isHidden);
		entries.sort(Comparator.comparingInt(PlayerScoreEntry::value).reversed().thenComparing(PlayerScoreEntry::owner));
		List<String> lines = new ArrayList<>(entries.size());
		for (PlayerScoreEntry entry : entries) {
			// Hypixel builds each line from a team's prefix and suffix around an invisible owner.
			Component name = entry.display() != null ? entry.display()
					: PlayerTeam.formatNameForTeam(board.getPlayersTeam(entry.owner()), entry.ownerName());
			lines.add(name.getString());
		}
		return lines;
	}
}
