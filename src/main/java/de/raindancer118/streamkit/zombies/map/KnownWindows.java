package de.raindancer118.streamkit.zombies.map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The windows zombies climb in through, per map and room, in Hypixel's world coordinates. Taken from
 * zombies-utils by Stachelbeere1248 (MIT, see licenses/). Prison is not in there; its spawns are learned.
 */
public final class KnownWindows {
	public record Window(String room, int number, double x, double y, double z) {
	}

	private static final KnownWindows BUNDLED = load();

	private final Map<String, List<Window>> byMap;

	private KnownWindows(Map<String, List<Window>> byMap) {
		this.byMap = byMap;
	}

	public static KnownWindows bundled() {
		return BUNDLED;
	}

	public List<Window> of(String map) {
		return byMap.getOrDefault(map, List.of());
	}

	private static KnownWindows load() {
		Map<String, List<Window>> maps = new HashMap<>();
		try (InputStream in = KnownWindows.class.getResourceAsStream("/assets/rainsstreamkit/zombies/windows.json")) {
			if (in == null) {
				return new KnownWindows(maps);
			}
			JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("maps").entrySet()) {
				List<Window> windows = new ArrayList<>();
				for (JsonElement w : e.getValue().getAsJsonArray()) {
					JsonObject o = w.getAsJsonObject();
					windows.add(new Window(o.get("room").getAsString(), o.get("n").getAsInt(),
							o.get("x").getAsDouble(), o.get("y").getAsDouble(), o.get("z").getAsDouble()));
				}
				maps.put(e.getKey(), List.copyOf(windows));
			}
		} catch (IOException | RuntimeException e) {
			// Without the table every spawn is learned, as on Prison.
		}
		return new KnownWindows(maps);
	}
}
