package de.raindancer118.streamkit.zombies;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The shotgun's pump: a moment after the shot it is racked back, which throws the spent shell, and pushed home.
 * Shells wait in the chamber until then, for every shooter; the motion is only drawn for the own gun.
 */
public final class Pump {
	/**
	 * Ticks after the shot: the pump starts back with the rack sound, hits the rear stop and throws the shell, and
	 * hits the front stop. Matched to the stops in the 870 recording.
	 */
	public static final int START = 4, EJECT = 7, HOME = 11;
	/** How far the pump runs back, in hand units: 2 model units at the first-person scale of 0.7. */
	public static final float TRAVEL = 2f / 16 * 0.7f;

	public record Shell(int shooter, String gun, long due) {
	}

	private final List<Shell> chambered = new ArrayList<>();
	private final List<Shell> racking = new ArrayList<>();
	private long firedAt = Long.MIN_VALUE / 2;

	public static boolean pumped(String gun) {
		return "shotgun".equals(gun);
	}

	/** The own shot, for the drawn pump. */
	public void fired(long gameTime) {
		firedAt = gameTime;
	}

	/** How far the own pump is back, 0 home, 1 fully racked. */
	public float back(long gameTime, float partial) {
		float t = gameTime - firedAt + partial;
		if (t <= START || t >= HOME) {
			return 0;
		}
		float x = t < EJECT ? (t - START) / (EJECT - START) : (HOME - t) / (HOME - EJECT);
		return x * x * (3 - 2 * x);
	}

	/**
	 * A shot that will be racked: with {@code shell} its case stays in the chamber until the pump is back, with
	 * {@code sound} the rack is heard.
	 */
	public void racked(int shooter, String gun, long gameTime, boolean shell, boolean sound) {
		if (shell) {
			chambered.add(new Shell(shooter, gun, gameTime + EJECT));
		}
		if (sound) {
			racking.add(new Shell(shooter, gun, gameTime + START));
		}
	}

	/** The shells thrown out by now, each only once. */
	public List<Shell> due(long gameTime) {
		return take(chambered, gameTime);
	}

	/** The pumps that start back by now, to be heard, each only once. */
	public List<Shell> starting(long gameTime) {
		return take(racking, gameTime);
	}

	private static List<Shell> take(List<Shell> from, long gameTime) {
		List<Shell> out = new ArrayList<>();
		for (Iterator<Shell> it = from.iterator(); it.hasNext(); ) {
			Shell shell = it.next();
			if (shell.due() <= gameTime) {
				out.add(shell);
				it.remove();
			}
		}
		return out;
	}

	public void clear() {
		chambered.clear();
		racking.clear();
		firedAt = Long.MIN_VALUE / 2;
	}
}
