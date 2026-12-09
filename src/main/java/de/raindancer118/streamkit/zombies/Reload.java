package de.raindancer118.streamkit.zombies;

/**
 * Follows the reload of the held gun. Hypixel shows a reload as damage on the gun's durability bar that runs out
 * when the clip is full again, so any damage counts as reloading. Ticked once per client tick, read every frame.
 */
public final class Reload {
	/** Ticks the gun takes to tilt in or out. */
	private static final int EASE = 4;

	private int slot = -1;
	private int startDamage;
	private int damage;
	private int ramp;
	private int lastRamp;

	public void tick(int heldSlot, int damage, int maxDamage) {
		boolean reloading = maxDamage > 0 && damage > 0;
		if (heldSlot != slot) {
			slot = heldSlot;
			ramp = lastRamp = 0;
			startDamage = reloading ? damage : 0;
		} else if (reloading && this.damage == 0) {
			startDamage = damage;
		}
		this.damage = reloading ? damage : 0;
		lastRamp = ramp;
		ramp = Math.clamp(ramp + (reloading ? 1 : -1), 0, EASE);
	}

	/** How far the gun is tilted into its reload pose, 0 to 1, smoothed between ticks. */
	public float tilt(float partialTick) {
		float t = (lastRamp + (ramp - lastRamp) * partialTick) / EASE;
		return t * t * (3 - 2 * t);
	}

	/** How much of the reload is done, 0 to 1, or -1 while not reloading or when the bar gives no clue. */
	public float progress() {
		if (damage == 0 || damage > startDamage) {
			return -1;
		}
		return 1 - (float) damage / startDamage;
	}
}
