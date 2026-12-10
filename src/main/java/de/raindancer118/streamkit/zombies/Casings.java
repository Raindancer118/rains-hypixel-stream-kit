package de.raindancer118.streamkit.zombies;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Spent cases thrown out of the guns: they tumble, bounce off the floor with a tink, stop at walls and lie there
 * for a few seconds. Pure physics in blocks per tick; the world is asked only where its solid blocks are.
 */
public final class Casings {
	public static final int MAX = 48;
	public static final int LIFETIME = 100;
	private static final double GRAVITY = 0.045;
	private static final double DRAG = 0.98;
	private static final int MAX_BOUNCES = 3;

	public enum Kind {
		PISTOL("casing_pistol", 0.014, 1.35f, "brass"),
		RIFLE("casing_rifle", 0.013, 1.15f, "brass"),
		SNIPER("casing_sniper", 0.017, 0.95f, "brass"),
		SHELL("shell_shotgun", 0.021, 1f, "shell");

		public final String model;
		/** Half the case's thickness in blocks, so it rests on the floor rather than in it. */
		public final double halfThickness;
		public final float pitch;
		public final String sound;

		Kind(String model, double halfThickness, float pitch, String sound) {
			this.model = model;
			this.halfThickness = halfThickness;
			this.pitch = pitch;
			this.sound = sound;
		}
	}

	/** The top of the solid shape at a point, or NaN when the point is in the air. */
	@FunctionalInterface
	public interface World {
		double top(double x, double y, double z);
	}

	@FunctionalInterface
	public interface Sink {
		Sink NONE = (kind, x, y, z, strength) -> {};

		void tink(Kind kind, double x, double y, double z, float strength);
	}

	public static final class Casing {
		public final Kind kind;
		public final float yaw;
		/** Size relative to the real casing, from the settings. */
		public final float scale;
		public double x, y, z, xo, yo, zo;
		public float tumble, tumbleO;
		private double vx, vy, vz;
		private float spin;
		private int age, bounces;
		private boolean resting;

		private Casing(Kind kind, double x, double y, double z, double vx, double vy, double vz, float yaw, float spin, float scale) {
			this.kind = kind;
			this.scale = scale;
			this.x = xo = x;
			this.y = yo = y;
			this.z = zo = z;
			this.vx = vx;
			this.vy = vy;
			this.vz = vz;
			this.yaw = yaw;
			this.spin = spin;
		}

		public boolean resting() {
			return resting;
		}

		double half() {
			return kind.halfThickness * scale;
		}

		public int age() {
			return age;
		}
	}

	private final List<Casing> casings = new ArrayList<>();

	/** The casing a gun throws out, or null for guns that fire no cartridges. */
	public static Kind kind(String gun) {
		return switch (gun) {
			case "pistol" -> Kind.PISTOL;
			case "rifle" -> Kind.RIFLE;
			case "sniper" -> Kind.SNIPER;
			case "shotgun", "double_barrel" -> Kind.SHELL;
			default -> null;
		};
	}

	public void eject(Kind kind, double x, double y, double z, double vx, double vy, double vz, float yaw, long seed) {
		eject(kind, x, y, z, vx, vy, vz, yaw, seed, 1f);
	}

	public void eject(Kind kind, double x, double y, double z, double vx, double vy, double vz, float yaw, long seed,
			float scale) {
		if (casings.size() >= MAX) {
			casings.removeFirst();
		}
		Random random = new Random(seed);
		// the extractor flips every case the same way; only the speed varies a little
		float spin = 30 + random.nextFloat() * 6;
		casings.add(new Casing(kind, x, y, z, vx, vy, vz, yaw, spin, scale));
	}

	public void tick(World world, Sink sink) {
		casings.removeIf(c -> ++c.age > LIFETIME);
		for (Casing c : casings) {
			c.xo = c.x;
			c.yo = c.y;
			c.zo = c.z;
			c.tumbleO = c.tumble;
			if (c.resting) {
				continue;
			}
			c.vy -= GRAVITY;
			c.vx *= DRAG;
			c.vy *= DRAG;
			c.vz *= DRAG;
			double nx = c.x + c.vx, ny = c.y + c.vy, nz = c.z + c.vz;
			double wall = world.top(nx, c.y, nz);
			if (!Double.isNaN(wall) && wall > c.y - c.half() + 0.01) {
				nx = c.x;
				nz = c.z;
				c.vx *= -0.3;
				c.vz *= -0.3;
			}
			double floor = world.top(nx, ny - c.half(), nz);
			if (!Double.isNaN(floor) && c.vy < 0) {
				ny = floor + c.half();
				double impact = -c.vy;
				if (impact > 0.06 && c.bounces < MAX_BOUNCES) {
					sink.tink(c.kind, nx, ny, nz, (float) Math.min(1, impact / 0.3));
					c.bounces++;
				}
				c.vy = impact * 0.35;
				c.vx *= 0.55;
				c.vz *= 0.55;
				c.spin *= 0.5f;
				if (c.vy < 0.05 || c.bounces >= MAX_BOUNCES) {
					rest(c);
				}
			}
			c.x = nx;
			c.y = ny;
			c.z = nz;
			if (!c.resting) {
				c.tumble += c.spin;
			}
		}
	}

	private static void rest(Casing c) {
		c.resting = true;
		c.vx = c.vy = c.vz = 0;
		// a case comes to lie on its side
		c.tumble = Math.round(c.tumble / 180f) * 180f;
	}

	public List<Casing> all() {
		return Collections.unmodifiableList(casings);
	}

	public void clear() {
		casings.clear();
	}
}
