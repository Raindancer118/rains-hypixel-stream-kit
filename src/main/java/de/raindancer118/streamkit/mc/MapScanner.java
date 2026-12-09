package de.raindancer118.streamkit.mc;

import de.raindancer118.streamkit.zombies.map.StratMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Feeds the strat map while you play Zombies: block columns of loaded chunks, the storeys you stand on,
 * hologram name tags that stay put, and where each mob is first seen. Only what the client already has.
 */
public final class MapScanner {
	private static final int RADIUS = 12;
	/** Doors open during a game, so chunks around you are scanned again now and then. */
	private static final int RESCAN_RADIUS = 2, RESCAN_TICKS = 200;
	private static final int CHUNKS_PER_TICK = 2;
	private static final int BELOW = 32, ABOVE = 48;
	/** A mob younger than this was spawned, not walked into view. */
	private static final int NEW_MOB_TICKS = 40;
	private static final List<int[]> OFFSETS = new ArrayList<>();

	static {
		for (int dx = -RADIUS; dx <= RADIUS; dx++) {
			for (int dz = -RADIUS; dz <= RADIUS; dz++) {
				OFFSETS.add(new int[]{dx, dz});
			}
		}
		OFFSETS.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
	}

	private final Map<Long, Long> scanned = new HashMap<>();
	private final Map<Integer, double[]> stands = new HashMap<>();
	private final Set<Integer> mobs = new HashSet<>();
	private String mapName;

	public void tick(Minecraft mc, StratMap map, long tick) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (map == null || player == null || level == null) {
			mapName = null;
			return;
		}
		if (!map.name().equals(mapName)) {
			mapName = map.name();
			scanned.clear();
			stands.clear();
			mobs.clear();
		}
		if (tick % 10 == 0 && player.onGround()) {
			map.floors().observe(player.getBlockY());
			map.visit(player.getX(), player.getZ());
		}
		scanChunks(level, map, player, tick);
		if (tick % 10 == 0) {
			entities(level, map, player);
		}
	}

	private void scanChunks(ClientLevel level, StratMap map, LocalPlayer player, long tick) {
		int pcx = player.getBlockX() >> 4, pcz = player.getBlockZ() >> 4;
		int budget = CHUNKS_PER_TICK;
		for (int[] o : OFFSETS) {
			int cx = pcx + o[0], cz = pcz + o[1];
			if (!level.hasChunk(cx, cz)) {
				continue;
			}
			long key = ((long) cx << 32) | (cz & 0xFFFFFFFFL);
			Long last = scanned.get(key);
			boolean near = Math.abs(o[0]) <= RESCAN_RADIUS && Math.abs(o[1]) <= RESCAN_RADIUS;
			if (last != null && !(near && tick - last >= RESCAN_TICKS)) {
				continue;
			}
			scanned.put(key, tick);
			scanChunk(level, map, cx, cz, player.getBlockY());
			if (--budget == 0) {
				return;
			}
		}
	}

	private static void scanChunk(ClientLevel level, StratMap map, int cx, int cz, int feet) {
		int yHi = Math.min(level.getMaxY(), feet + ABOVE), yLo = Math.max(level.getMinY(), feet - BELOW);
		int eye = StratMap.cut(feet);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		List<int[]> runs = new ArrayList<>();
		for (int x = cx << 4; x < (cx << 4) + 16; x++) {
			for (int z = cz << 4; z < (cz << 4) + 16; z++) {
				runs.clear();
				int[] run = null;
				for (int y = yHi; y >= yLo; y--) {
					BlockState state = level.getBlockState(pos.set(x, y, z));
					// Map colour NONE is air, glass, barriers: things you see through from above.
					if (state.getMapColor(level, pos) == MapColor.NONE) {
						run = null;
						continue;
					}
					if (run == null) {
						// bottom, top, top block, wall block
						int block = Block.getId(state);
						run = new int[]{y, y, block, block};
						runs.add(run);
					}
					run[0] = y;
					if (y == eye) {
						run[3] = Block.getId(state);
					}
				}
				int n = runs.size();
				int[] bo = new int[n], to = new int[n], tc = new int[n], wc = new int[n];
				for (int i = 0; i < n; i++) {
					int[] r = runs.get(i);
					bo[i] = r[0];
					to[i] = r[1];
					tc[i] = r[2];
					wc[i] = r[3];
				}
				map.terrain().put(x, z, bo, to, tc, wc);
			}
		}
	}

	private void entities(ClientLevel level, StratMap map, LocalPlayer player) {
		Set<Integer> alive = new HashSet<>();
		for (Entity e : level.entitiesForRendering()) {
			if (e instanceof ArmorStand stand) {
				if (!stand.isInvisible() || !stand.isCustomNameVisible() || stand.getCustomName() == null) {
					continue;
				}
				alive.add(stand.getId());
				double[] now = {stand.getX(), stand.getY(), stand.getZ()};
				double[] before = stands.put(stand.getId(), now);
				// Only holograms that held still between two looks: shops and machines, not bobbing power-ups.
				if (before != null && before[0] == now[0] && before[1] == now[1] && before[2] == now[2]) {
					map.markers().observe(stand.getCustomName().getString(), now[0], now[1], now[2]);
				}
			} else if (e instanceof Mob mob && !(mob instanceof AbstractVillager) && !mob.isCustomNameVisible()
					&& mobs.add(mob.getId()) && mob.tickCount < NEW_MOB_TICKS && player.distanceTo(mob) < 48) {
				map.spawns().observe(mob.getX(), mob.getY(), mob.getZ());
			}
		}
		stands.keySet().retainAll(alive);
	}
}
