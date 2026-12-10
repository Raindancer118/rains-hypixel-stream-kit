package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Where each gun's spent cases leave it, as written by {@code tools/weapons/generate.py}, and the slide of the
 * pistol that snaps back to open its port.
 */
public final class Ports {
	/** How far the pistol slide runs back at the peak of the kick, in hand units (1.6 model units at scale 0.7). */
	public static final float SLIDE_TRAVEL = 1.6f / 16 * 0.7f;

	private final Map<String, float[]> right = new HashMap<>();

	private Ports() {
	}

	public static Ports load() {
		try (InputStream in = Ports.class.getResourceAsStream("/assets/rainsstreamkit/zombies_ports.json")) {
			if (in == null) {
				return new Ports();
			}
			return read(new InputStreamReader(in, StandardCharsets.UTF_8));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	static Ports read(Reader reader) {
		Ports ports = new Ports();
		JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
		for (String gun : root.keySet()) {
			JsonObject entry = root.getAsJsonObject(gun);
			float[] port = floats(entry, "port");
			float[] t = floats(entry, "translation");
			float[] s = floats(entry, "scale");
			// the last slot keeps the translation's x, which the left hand mirrors
			float[] at = {0, 0, 0, t[0] / 16};
			for (int i = 0; i < 3; i++) {
				at[i] = t[i] / 16 + s[i] * (port[i] / 16 - 0.5f);
			}
			ports.right.put(gun, at);
		}
		return ports;
	}

	/**
	 * The port in the hand's pose space before the item is drawn, or null for a gun without cases. The left-hand
	 * display mirrors only the translation, the model itself is not flipped.
	 */
	public float[] inHand(String gun, boolean leftHand) {
		float[] at = right.get(gun);
		if (at == null) {
			return null;
		}
		float shift = leftHand ? -2 * at[3] : 0;
		return new float[] {at[0] + shift, at[1], at[2]};
	}

	/**
	 * The hand is drawn with the fixed HUD FOV, the world with the player's. A point in view space keeps its place
	 * on screen at the same depth when x and y are stretched by the ratio of the two half-angle tangents.
	 */
	public static float[] toWorldFov(float[] view, float hudFov, float worldFov) {
		float k = (float) (Math.tan(Math.toRadians(worldFov / 2)) / Math.tan(Math.toRadians(hudFov / 2)));
		return new float[] {view[0] * k, view[1] * k, view[2]};
	}

	/** How far the slide is back for a kick of the given gun strength, peaking at {@link #SLIDE_TRAVEL}. */
	public static float slideBack(float kick, float strength) {
		return strength <= 0 ? 0 : SLIDE_TRAVEL * Math.min(1, kick / strength);
	}

	private static float[] floats(JsonObject entry, String key) {
		var array = entry.getAsJsonArray(key);
		return new float[] {array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat()};
	}
}
