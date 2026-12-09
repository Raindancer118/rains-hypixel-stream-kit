package de.raindancer118.streamkit.zombies;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Works out shots, hits and headshots from what the client sees anyway: the ammo on the held gun,
 * where we aimed, and which mobs flash red.
 *
 * <p>Hypixel never tells the client "your shot hit", so this is an estimate. A shot is a drop of the
 * clip (the stack size) or, failing that, of the reserve (the XP level) on the same gun. It hit when a
 * mob on its line of fire gets hurt within {@link #WINDOW_TICKS}. The aim is taken from the tick the
 * use key was last held, because the ammo update only arrives a ping later.
 */
public final class ShotTracker {
	public record Vec(double x, double y, double z) {
	}

	public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
		Box inflate(double by) {
			return new Box(minX - by, minY - by, minZ - by, maxX + by, maxY + by, maxZ + by);
		}
	}

	/** One client tick: what is in the hand and where we look. A slot of -1 means nothing to shoot with. */
	public record Sample(int heldSlot, String heldName, int count, int xpLevel, boolean useDown, Vec eye, Vec look) {
	}

	public record Outcome(long tick, String weapon, boolean hit, boolean headshot) {
	}

	/** Ping plus Hypixel's hurt packet; longer windows start crediting teammates' hits. */
	static final int WINDOW_TICKS = 12;
	private static final int AIM_LOOKBACK_TICKS = 20;
	private static final double REACH = 128;
	private static final double HIT_SLACK = 0.3;

	private record Pose(long tick, Vec eye, Vec look, boolean useDown) {
	}

	private static final class Shot {
		final long tick;
		final String weapon;
		final Vec eye;
		final Vec look;
		boolean hit;
		boolean headshot;

		Shot(long tick, String weapon, Vec eye, Vec look) {
			this.tick = tick;
			this.weapon = weapon;
			this.eye = eye;
			this.look = look;
		}
	}

	private final Consumer<Outcome> sink;
	private final Deque<Pose> poses = new ArrayDeque<>();
	private final List<Shot> pending = new ArrayList<>();
	private final Set<Long> hurtSeen = new HashSet<>();
	private Sample previous;

	public ShotTracker(Consumer<Outcome> sink) {
		this.sink = sink;
	}

	public void tick(long tick, Sample sample) {
		poses.addLast(new Pose(tick, sample.eye(), sample.look(), sample.useDown()));
		while (poses.size() > AIM_LOOKBACK_TICKS + 1) {
			poses.removeFirst();
		}

		if (isShot(previous, sample)) {
			Pose aim = aim(sample);
			pending.add(new Shot(tick, sample.heldName(), aim.eye(), aim.look()));
		}
		previous = sample;

		Iterator<Shot> it = pending.iterator();
		while (it.hasNext()) {
			Shot shot = it.next();
			if (tick - shot.tick > WINDOW_TICKS) {
				it.remove();
				sink.accept(new Outcome(shot.tick, shot.weapon, shot.hit, shot.headshot));
			}
		}
		if (hurtSeen.size() > 512) {
			hurtSeen.clear();
		}
	}

	/** A mob (never a player) took damage this tick. */
	public void hurt(long tick, int entityId, Box box) {
		if (!hurtSeen.add(tick * 1_000_003L + entityId)) {
			return;
		}
		Box target = box.inflate(HIT_SLACK);
		for (int i = pending.size() - 1; i >= 0; i--) {
			Shot shot = pending.get(i);
			if (shot.hit || shot.tick > tick) {
				continue;
			}
			Vec entry = entry(shot.eye, shot.look, target);
			if (entry != null) {
				shot.hit = true;
				double height = box.maxY() - box.minY();
				shot.headshot = entry.y() >= box.maxY() - Math.max(0.45, height * 0.25);
				return;
			}
		}
	}

	private static boolean isShot(Sample before, Sample now) {
		if (before == null || now.heldSlot() < 0 || before.heldSlot() != now.heldSlot()
				|| !before.heldName().equals(now.heldName())) {
			return false;
		}
		if (now.count() < before.count()) {
			return true;
		}
		// Reloading moves the reserve into the clip, so a reserve drop only counts with a steady clip.
		return now.count() == before.count() && now.xpLevel() < before.xpLevel();
	}

	private Pose aim(Sample now) {
		Iterator<Pose> back = poses.descendingIterator();
		while (back.hasNext()) {
			Pose pose = back.next();
			if (pose.useDown()) {
				return pose;
			}
		}
		return poses.getLast();
	}

	/** Where a ray from {@code origin} along {@code dir} enters the box, or null when it never does. */
	static Vec entry(Vec origin, Vec dir, Box box) {
		double len = Math.sqrt(dir.x() * dir.x() + dir.y() * dir.y() + dir.z() * dir.z());
		if (len == 0) {
			return null;
		}
		double[] o = {origin.x(), origin.y(), origin.z()};
		double[] d = {dir.x() / len, dir.y() / len, dir.z() / len};
		double[] min = {box.minX(), box.minY(), box.minZ()};
		double[] max = {box.maxX(), box.maxY(), box.maxZ()};
		double near = 0;
		double far = REACH;
		for (int a = 0; a < 3; a++) {
			if (Math.abs(d[a]) < 1e-12) {
				if (o[a] < min[a] || o[a] > max[a]) {
					return null;
				}
				continue;
			}
			double t1 = (min[a] - o[a]) / d[a];
			double t2 = (max[a] - o[a]) / d[a];
			near = Math.max(near, Math.min(t1, t2));
			far = Math.min(far, Math.max(t1, t2));
			if (near > far) {
				return null;
			}
		}
		return new Vec(o[0] + d[0] * near, o[1] + d[1] * near, o[2] + d[2] * near);
	}
}
