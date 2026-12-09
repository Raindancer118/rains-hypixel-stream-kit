package de.raindancer118.streamkit.zombies.map;

/** The top-face texture of each block, as the map draws it. In game these come from the loaded resource packs. */
public interface BlockTiles {
	/** Pixels per block edge. */
	int size();

	/** {@code size * size} ARGB pixels row by row, already tinted, or null for a block without a texture. */
	int[] top(int block);

	/** The same textures at {@code px} pixels per block, sampled, for big regions and the stream overlay. */
	static BlockTiles scaled(BlockTiles source, int px) {
		if (px == source.size()) {
			return source;
		}
		return new BlockTiles() {
			@Override
			public int size() {
				return px;
			}

			@Override
			public int[] top(int block) {
				int[] full = source.top(block);
				if (full == null) {
					return null;
				}
				int n = source.size();
				int[] out = new int[px * px];
				for (int y = 0; y < px; y++) {
					for (int x = 0; x < px; x++) {
						out[y * px + x] = full[(y * n / px) * n + x * n / px];
					}
				}
				return out;
			}
		};
	}
}
