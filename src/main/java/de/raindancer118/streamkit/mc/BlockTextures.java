package de.raindancer118.streamkit.mc;

import com.mojang.blaze3d.platform.NativeImage;
import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.zombies.map.BlockTiles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Top-face textures of blocks from the loaded models and resource packs, the way a block looks from above:
 * the highest upward quad of its model (a slab's top, a carpet, a grass block's green top), tinted with the
 * block's default tint. Animated textures use their first frame.
 */
public final class BlockTextures implements BlockTiles {
	public static final int SIZE = 16;
	private static final int[] NONE = new int[0];

	private final Map<Integer, int[]> cache = new ConcurrentHashMap<>();

	@Override
	public int size() {
		return SIZE;
	}

	@Override
	public int[] top(int block) {
		int[] tile = cache.computeIfAbsent(block, BlockTextures::load);
		return tile.length == 0 ? null : tile;
	}

	/** After a resource pack change the textures are read again. */
	public void clear() {
		cache.clear();
	}

	private static int[] load(int id) {
		try {
			BlockState state = Block.stateById(id);
			if (state.isAir()) {
				return NONE;
			}
			Minecraft mc = Minecraft.getInstance();
			BlockStateModel model = mc.getModelManager().getBlockStateModelSet().get(state);
			List<BlockStateModelPart> parts = new ArrayList<>();
			model.collectParts(RandomSource.create(42L), parts);
			BakedQuad best = null;
			float bestY = Float.NEGATIVE_INFINITY;
			for (BlockStateModelPart part : parts) {
				for (Direction side : new Direction[]{Direction.UP, null}) {
					for (BakedQuad quad : part.getQuads(side)) {
						if (quad.direction() != Direction.UP) {
							continue;
						}
						float y = Math.max(Math.max(quad.position0().y(), quad.position1().y()), Math.max(quad.position2().y(), quad.position3().y()));
						if (y > bestY) {
							bestY = y;
							best = quad;
						}
					}
				}
			}
			TextureAtlasSprite sprite = best != null ? best.materialInfo().sprite() : model.particleMaterial().sprite();
			int tint = 0xFFFFFF;
			if (best != null && best.materialInfo().isTinted()) {
				BlockTintSource source = mc.getBlockColors().getTintSource(state, best.materialInfo().tintIndex());
				if (source != null) {
					tint = source.color(state) & 0xFFFFFF;
				}
			}
			Identifier name = sprite.contents().name();
			Identifier file = Identifier.fromNamespaceAndPath(name.getNamespace(), "textures/" + name.getPath() + ".png");
			try (InputStream in = mc.getResourceManager().open(file); NativeImage image = NativeImage.read(in)) {
				int w = image.getWidth();
				int[] tile = new int[SIZE * SIZE];
				for (int y = 0; y < SIZE; y++) {
					for (int x = 0; x < SIZE; x++) {
						tile[y * SIZE + x] = multiply(image.getPixel(x * w / SIZE, y * w / SIZE), tint);
					}
				}
				return tile;
			}
		} catch (Exception e) {
			StreamKit.LOG.debug("No map texture for block {}: {}", id, e.toString());
			return NONE;
		}
	}

	private static int multiply(int argb, int rgb) {
		int r = (argb >> 16 & 255) * (rgb >> 16 & 255) / 255;
		int g = (argb >> 8 & 255) * (rgb >> 8 & 255) / 255;
		int b = (argb & 255) * (rgb & 255) / 255;
		return (argb & 0xFF000000) | r << 16 | g << 8 | b;
	}
}
