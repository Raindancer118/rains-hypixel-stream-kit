package de.raindancer118.streamkit.zombies;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Shots, hits and headshots as Hypixel reports them. The XP level is the held gun's total ammo, so each drop on the
 * same gun is a shot (the clip count changes a tick earlier or later and would count twice). Every bullet that hits
 * pays gold at once, "+N Gold", with "(Critical Hit)" for the head; that line lands within a tick of the ammo drop.
 * Gold far from a shot is window repair or the knife.
 */
public final class ShotTracker {
	/** One client tick: the held gun and its total ammo. A slot of -1 means nothing to shoot with. */
	public record Sample(int heldSlot, String heldName, int ammo) {
	}

	public record Outcome(long tick, String weapon, boolean hit, boolean headshot) {
	}

	public enum Gold { HIT, HEADSHOT }

	/** Ticks after a shot its gold may still arrive. */
	static final int WINDOW_TICKS = 4;
	/** Gold may beat the ammo update by this many ticks. */
	private static final int EARLY_TICKS = 2;
	/** More than this in one tick is Hypixel resetting ammo, not shooting. */
	private static final int MAX_SHOTS_PER_TICK = 5;
	private static final Pattern GOLD = Pattern.compile("^\\+\\d+ Gold( \\(Critical Hit\\))?$");

	private static final class Shot {
		final long tick;
		final String weapon;
		boolean hit;
		boolean headshot;

		Shot(long tick, String weapon) {
			this.tick = tick;
			this.weapon = weapon;
		}
	}

	private record Earned(long tick, Gold gold) {
	}

	private final Consumer<Outcome> sink;
	private final Deque<Shot> pending = new ArrayDeque<>();
	private final Deque<Earned> unclaimed = new ArrayDeque<>();
	private Sample previous;

	public ShotTracker(Consumer<Outcome> sink) {
		this.sink = sink;
	}

	/** The kind of a chat line, or null when it is no hit payout. */
	public static Gold gold(String plainChat) {
		var m = GOLD.matcher(plainChat.strip());
		if (!m.matches()) {
			return null;
		}
		return m.group(1) == null ? Gold.HIT : Gold.HEADSHOT;
	}

	public void tick(long tick, Sample sample) {
		int shots = shots(previous, sample);
		previous = sample;
		for (int i = 0; i < shots; i++) {
			Shot shot = new Shot(tick, sample.heldName());
			pending.addLast(shot);
		}
		if (shots > 0) {
			// Gold that came in just before its ammo update belongs to the newest shot.
			for (Iterator<Earned> it = unclaimed.iterator(); it.hasNext(); ) {
				Earned e = it.next();
				if (tick - e.tick <= EARLY_TICKS) {
					credit(pending.peekLast(), e.gold);
				}
				it.remove();
			}
		}
		unclaimed.removeIf(e -> tick - e.tick > EARLY_TICKS);
		while (!pending.isEmpty() && tick - pending.peekFirst().tick > WINDOW_TICKS) {
			Shot shot = pending.removeFirst();
			sink.accept(new Outcome(shot.tick, shot.weapon, shot.hit, shot.headshot));
		}
	}

	/** A hit payout arrived; null (not a payout) is ignored. */
	public void gold(long tick, Gold gold) {
		if (gold == null) {
			return;
		}
		Shot latest = pending.peekLast();
		if (latest != null && tick - latest.tick <= WINDOW_TICKS) {
			credit(latest, gold);
		} else {
			unclaimed.addLast(new Earned(tick, gold));
		}
	}

	private static void credit(Shot shot, Gold gold) {
		shot.hit = true;
		shot.headshot |= gold == Gold.HEADSHOT;
	}

	private static int shots(Sample before, Sample now) {
		if (before == null || now.heldSlot() < 0 || before.heldSlot() != now.heldSlot()
				|| !before.heldName().equals(now.heldName())) {
			return 0;
		}
		int drop = before.ammo() - now.ammo();
		return drop > 0 && drop <= MAX_SHOTS_PER_TICK ? drop : 0;
	}
}
