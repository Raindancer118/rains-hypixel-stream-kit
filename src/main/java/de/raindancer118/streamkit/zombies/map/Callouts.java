package de.raindancer118.streamkit.zombies.map;

/** Room names in a column beside the map, each as level with its room as the others allow. */
public final class Callouts {
	private Callouts() {
	}

	/**
	 * The top of each label, for rooms at these heights on screen: no two closer than a line, all between
	 * {@code top} and {@code bottom} while they fit, in the same order as their rooms so the lines do not cross.
	 */
	public static int[] stack(int[] anchors, int line, int top, int bottom) {
		Integer[] order = new Integer[anchors.length];
		for (int i = 0; i < order.length; i++) {
			order[i] = i;
		}
		java.util.Arrays.sort(order, (a, b) -> anchors[a] != anchors[b] ? Integer.compare(anchors[a], anchors[b]) : Integer.compare(a, b));
		int[] y = new int[anchors.length];
		int prev = Integer.MIN_VALUE / 2;
		for (int i : order) {
			y[i] = Math.max(Math.max(anchors[i] - line / 2, top), prev + line);
			prev = y[i];
		}
		int next = bottom;
		for (int k = order.length - 1; k >= 0; k--) {
			int i = order[k];
			y[i] = Math.max(top, Math.min(y[i], next - line));
			next = y[i];
		}
		return y;
	}
}
