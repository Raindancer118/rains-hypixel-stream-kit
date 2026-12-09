package de.raindancer118.streamkit.zombies;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import de.raindancer118.streamkit.core.Files2;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** The best run per map and difficulty: furthest round, then a win, then fastest. */
public final class PersonalBests {
	/** {@code reached[n]} is when round n began, counted from round 1, or -1. */
	public record Run(int bestRound, long durationMs, boolean won, long[] reached) {
		public long reachedAt(int round) {
			return reached != null && round >= 0 && round < reached.length ? reached[round] : -1;
		}
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private final Path file;
	private final Map<String, Run> runs = new LinkedHashMap<>();

	public PersonalBests(Path file) {
		this.file = file;
		if (Files.exists(file)) {
			try {
				Map<String, Run> loaded = GSON.fromJson(Files.readString(file), new TypeToken<Map<String, Run>>() {
				}.getType());
				if (loaded != null) {
					runs.putAll(loaded);
				}
			} catch (IOException | JsonParseException e) {
				// A hand-edited or half-written file: start over rather than break the game.
			}
		}
	}

	public synchronized Run get(String map, String difficulty) {
		return runs.get(key(map, difficulty));
	}

	/** Every best, keyed "map | difficulty", in the order they were first set. */
	public synchronized Map<String, Run> all() {
		return new LinkedHashMap<>(runs);
	}

	/** Records the run if it is the new best; returns whether it was. */
	public synchronized boolean offer(String map, String difficulty, int round, long durationMs, boolean won, long[] reached) {
		String key = key(map, difficulty);
		Run old = runs.get(key);
		boolean better = old == null
				|| round > old.bestRound()
				|| (round == old.bestRound() && won && !old.won())
				|| (round == old.bestRound() && won == old.won() && durationMs < old.durationMs());
		if (better) {
			runs.put(key, new Run(round, durationMs, won, reached.clone()));
			save();
		}
		return better;
	}

	private void save() {
		try {
			Files2.writeAtomically(file, GSON.toJson(runs));
		} catch (IOException ignored) {
			// Losing a PB file write is not worth crashing a stream over; the next best retries.
		}
	}

	private static String key(String map, String difficulty) {
		return map + " | " + difficulty;
	}
}
