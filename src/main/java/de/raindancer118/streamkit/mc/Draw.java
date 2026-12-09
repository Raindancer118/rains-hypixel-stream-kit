package de.raindancer118.streamkit.mc;

import com.google.gson.JsonObject;
import de.raindancer118.streamkit.zombies.Boards;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;

/** The two shapes the mod draws in game, matching the overlays: a scoreboard sidebar and an item tooltip. */
public final class Draw {
	public static final int LINE = 9;
	public static final int TIP_LINE = 10;
	private static final int SIDEBAR_GAP = 8;

	private Draw() {
	}

	public static Font font() {
		return Minecraft.getInstance().font;
	}

	public static int boardWidth(Boards.Board board, JsonObject z, long now) {
		Font font = font();
		int width = font.width(board.title());
		for (Boards.Line line : board.lines()) {
			int right = font.width(Boards.fill(line.right(), z, now));
			width = Math.max(width, font.width(line.left()) + (right > 0 ? SIDEBAR_GAP + right : 0));
		}
		return width + 4;
	}

	public static int boardHeight(Boards.Board board) {
		return LINE + 1 + board.lines().size() * LINE + 1;
	}

	/** Like the scoreboard: a darker title row, translucent lines, values flush right. */
	public static void board(GuiGraphicsExtractor g, Boards.Board board, JsonObject z, long now, int x, int y) {
		Font font = font();
		int width = boardWidth(board, z, now);
		int height = boardHeight(board);
		g.fill(x, y, x + width, y + LINE + 1, 0x66000000);
		g.fill(x, y + LINE + 1, x + width, y + height, 0x4C000000);
		g.text(font, board.title(), x + (width - font.width(board.title())) / 2, y + 1, 0xFFFFFFFF, true);
		int row = y + LINE + 1;
		for (Boards.Line line : board.lines()) {
			if (!line.key().equals("gap")) {
				g.text(font, line.left(), x + 2, row, 0xFFFFFFFF, true);
				String right = Boards.fill(line.right(), z, now);
				g.text(font, right, x + width - 2 - font.width(right), row, 0xFFFFFFFF, true);
			}
			row += LINE;
		}
	}

	public static int tooltipWidth(List<String> lines) {
		int width = 0;
		for (String line : lines) {
			width = Math.max(width, font().width(line));
		}
		return width + 8;
	}

	public static int tooltipHeight(List<String> lines) {
		return lines.size() * TIP_LINE + 2 + 6;
	}

	/** The vanilla item tooltip look: near-black purple, a violet border that darkens downwards. */
	public static void tooltip(GuiGraphicsExtractor g, List<String> lines, int x, int y) {
		int w = tooltipWidth(lines);
		int h = tooltipHeight(lines);
		g.fill(x, y + 1, x + w, y + h - 1, 0xF0100010);
		g.fill(x + 1, y, x + w - 1, y + 1, 0xF0100010);
		g.fill(x + 1, y + h - 1, x + w - 1, y + h, 0xF0100010);
		g.fillGradient(x + 1, y + 2, x + 2, y + h - 2, 0xFF5000FF, 0xFF28007F);
		g.fillGradient(x + w - 2, y + 2, x + w - 1, y + h - 2, 0xFF5000FF, 0xFF28007F);
		g.fill(x + 1, y + 1, x + w - 1, y + 2, 0xFF5000FF);
		g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0xFF28007F);
		int row = y + 4;
		for (int n = 0; n < lines.size(); n++) {
			g.text(font(), lines.get(n), x + 4, row, 0xFFFFFFFF, true);
			row += TIP_LINE + (n == 0 ? 2 : 0);
		}
	}
}
