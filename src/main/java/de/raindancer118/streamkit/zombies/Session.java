package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonObject;

/** Totals since the game started or since {@code /rsk reset}. */
public final class Session {
	private int games;
	private int bestRound;
	private String bestMap = "";
	private int shots;
	private int hits;
	private int headshots;
	private int gold;
	private int revives;
	private int downs;
	private int clips;

	public synchronized void add(ZombiesGame game) {
		games++;
		if (game.round() > bestRound) {
			bestRound = game.round();
			bestMap = game.map();
		}
		shots += game.shots();
		hits += game.hits();
		headshots += game.headshots();
		gold += game.goldEarned();
		revives += game.revivesGiven();
		downs += game.downs();
	}

	public synchronized void clip() {
		clips++;
	}

	public synchronized void reset() {
		games = bestRound = shots = hits = headshots = gold = revives = downs = clips = 0;
		bestMap = "";
	}

	public synchronized JsonObject json() {
		JsonObject o = new JsonObject();
		o.addProperty("games", games);
		o.addProperty("bestRound", bestRound);
		o.addProperty("bestMap", bestMap);
		o.addProperty("shots", shots);
		o.addProperty("hits", hits);
		o.addProperty("headshots", headshots);
		o.addProperty("gold", gold);
		o.addProperty("revives", revives);
		o.addProperty("downs", downs);
		o.addProperty("clips", clips);
		o.add("board", Boards.session(o).json());
		return o;
	}
}
