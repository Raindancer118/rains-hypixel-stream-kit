package de.raindancer118.streamkit.zombies.map;

import java.util.ArrayList;
import java.util.List;

/** Keeps room names on a small map from covering each other: a label that would, steps a line down or up. */
public final class Labels {
	private static final int[] STEPS = {0, 1, -1, 2, -2, 3, -3};

	private final int lineHeight;
	private final List<int[]> taken = new ArrayList<>();

	public Labels(int lineHeight) {
		this.lineHeight = lineHeight;
	}

	/** Places a label of this width centred on {@code centreX} with its top near {@code top}; returns the top it got. */
	public int place(int centreX, int top, int width) {
		int left = centreX - width / 2;
		for (int step : STEPS) {
			int y = top + step * lineHeight;
			if (taken.stream().noneMatch(t -> left < t[2] && t[0] < left + width && y < t[3] && t[1] < y + lineHeight)) {
				taken.add(new int[]{left, y, left + width, y + lineHeight});
				return y;
			}
		}
		taken.add(new int[]{left, top, left + width, top + lineHeight});
		return top;
	}
}
