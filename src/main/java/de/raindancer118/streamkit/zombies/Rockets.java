package de.raindancer118.streamkit.zombies;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Rocket Launcher's round: it flies out of the tube with the shot, the tube stays empty while Hypixel's reload
 * bar runs, and the next rocket slides in near the end of it. Hypixel shows a reload as damage on the launcher
 * that runs out, which it also sends for other players' launchers, so every holder is tracked by entity id.
 */
public final class Rockets {
	/** Share of the reload at which the new rocket sits in the tube. */
	static final float INSERT = 0.75f;
	/** Share of the reload the rocket takes to slide in. */
	static final float SLIDE = 0.25f;
	/** Ticks the tube shows empty after a shot when no reload follows, as with rounds left in the clip. */
	static final int GRACE = 10;
	/** Ticks a fired rocket is drawn before it is out of sight anyway. */
	static final int FLIGHT = 16;

	@FunctionalInterface
	public interface Hit {
		boolean solid(double x, double y, double z);
	}

	public static final class Flight {
		public final float yaw, pitch;
		public double x, y, z, xo, yo, zo;
		private final double vx, vy, vz;
		private int age;

		private Flight(double x, double y, double z, double vx, double vy, double vz, float yaw, float pitch) {
			this.x = xo = x;
			this.y = yo = y;
			this.z = zo = z;
			this.vx = vx;
			this.vy = vy;
			this.vz = vz;
			this.yaw = yaw;
			this.pitch = pitch;
		}
	}

	private static final class Tube {
		long firedAt = Long.MIN_VALUE / 2;
		int startDamage;
	}

	private final Map<Integer, Tube> tubes = new HashMap<>();
	private final List<Flight> flights = new ArrayList<>();

	public void fired(int holder, long tick) {
		tubes.computeIfAbsent(holder, h -> new Tube()).firedAt = tick;
	}

	/** How far the holder's next rocket is in the tube: 0 empty, 1 loaded, in between while it slides in. */
	public float loaded(int holder, int damage, long tick) {
		Tube tube = tubes.get(holder);
		if (damage <= 0) {
			if (tube == null) {
				return 1;
			}
			tube.startDamage = 0;
			return tick - tube.firedAt < GRACE ? 0 : 1;
		}
		if (tube == null) {
			tube = new Tube();
			tubes.put(holder, tube);
		}
		tube.firedAt = Long.MIN_VALUE / 2;
		tube.startDamage = Math.max(tube.startDamage, damage);
		float progress = 1 - (float) damage / tube.startDamage;
		return Math.clamp((progress - (INSERT - SLIDE)) / SLIDE, 0f, 1f);
	}

	public void launch(double x, double y, double z, double vx, double vy, double vz, float yaw, float pitch) {
		flights.add(new Flight(x, y, z, vx, vy, vz, yaw, pitch));
	}

	public void tick(Hit hit) {
		flights.removeIf(f -> {
			f.xo = f.x;
			f.yo = f.y;
			f.zo = f.z;
			f.x += f.vx;
			f.y += f.vy;
			f.z += f.vz;
			return ++f.age >= FLIGHT || hit.solid(f.x, f.y, f.z);
		});
	}

	public List<Flight> flights() {
		return flights;
	}

	public void clear() {
		tubes.clear();
		flights.clear();
	}
}
