package de.raindancer118.streamkit.mc;

import com.google.gson.JsonObject;
import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.core.Config;
import de.raindancer118.streamkit.zombies.Boards;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The stats sidebar in game, when switched on. It shows what the stats overlay shows. */
public final class StreamKitHud implements HudElement {
	private static final int MARGIN = 4;

	private final StreamKit mod;

	public StreamKitHud(StreamKit mod) {
		this.mod = mod;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		Config config = mod.config();
		if (!config.hud) {
			return;
		}
		JsonObject z = mod.zombies().live();
		if (z == null) {
			return;
		}
		long now = System.currentTimeMillis();
		Boards.Board board = Boards.stats(z, config.hiddenLines);
		int w = Draw.boardWidth(board, z, now);
		int h = Draw.boardHeight(board);
		boolean right = config.hudCorner == Config.HudCorner.TOP_RIGHT || config.hudCorner == Config.HudCorner.BOTTOM_RIGHT;
		boolean bottom = config.hudCorner == Config.HudCorner.BOTTOM_LEFT || config.hudCorner == Config.HudCorner.BOTTOM_RIGHT;
		int x = right ? g.guiWidth() - w - MARGIN : MARGIN;
		// Bottom corners sit above the hotbar row so they never cover hearts or ammo.
		int y = bottom ? g.guiHeight() - h - 40 : MARGIN;
		Draw.board(g, board, z, now, x, y);
	}
}
