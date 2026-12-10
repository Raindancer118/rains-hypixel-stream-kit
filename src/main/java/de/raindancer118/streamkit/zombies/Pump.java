package de.raindancer118.streamkit.zombies;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The shotgun's pump: a moment after the shot it is racked back, which throws the spent shell, and pushed home.
 * Shells wait in the chamber until then, for every shooter; the motion is only drawn for the own gun.
 */
public final class Pump {
	/** Ticks after the shot: the pump starts back, is fully back and throws the shell, and is home again. */
	static final int START = 3, EJECT = 6, HOME = 9;
	/** How far the pump runs back, in hand units: 2 model units at the first-person scale of 0.7. */
	public static final float TRAVEL = 2f / 16 * 0.7f;

	public record Shell(int shooter, String gun, long due) {
	}

	private final List<Shell> chambered = new ArrayList<>();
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

	/** A shot whose shell stays in the chamber until the pump is racked. */
	public void racked(int shooter, String gun, long gameTime) {
		chambered.add(new Shell(shooter, gun, gameTime + EJECT));
	}

	/** The shells thrown out by now, each only once. */
	public List<Shell> due(long gameTime) {
		List<Shell> out = new ArrayList<>();
		for (Iterator<Shell> it = chambered.iterator(); it.hasNext(); ) {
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
		firedAt = Long.MIN_VALUE / 2;
	}
}
