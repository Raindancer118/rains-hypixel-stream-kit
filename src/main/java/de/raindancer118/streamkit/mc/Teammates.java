package de.raindancer118.streamkit.mc;

import de.raindancer118.streamkit.zombies.map.Sight;
import de.raindancer118.streamkit.zombies.map.StratMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** The other players you can see right now: on screen and not behind a wall. Nobody else goes on the map. */
public final class Teammates {
	private Teammates() {
	}

	public static List<StratMap.Mate> inSight(Minecraft mc) {
		LocalPlayer me = mc.player;
		if (me == null || mc.level == null) {
			return List.of();
		}
		Vec3 eye = me.getEyePosition();
		double aspect = mc.getWindow().getWidth() / (double) Math.max(1, mc.getWindow().getHeight());
		double fov = mc.options.fov().get();
		List<StratMap.Mate> seen = new ArrayList<>();
		for (Player other : mc.level.players()) {
			if (other == me || other.isSpectator() || other.isInvisible()) {
				continue;
			}
			Vec3 at = other.position().add(0, other.getBbHeight() / 2, 0);
			if (Sight.inView(at.x - eye.x, at.y - eye.y, at.z - eye.z, me.getYRot(), me.getXRot(), fov, aspect) && me.hasLineOfSight(other)) {
				seen.add(new StratMap.Mate(other.getGameProfile().name(), other.getX(), other.getZ()));
			}
		}
		return seen;
	}
}
