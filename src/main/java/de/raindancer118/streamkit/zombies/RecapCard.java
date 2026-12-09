package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonObject;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * The finished game as a PNG: the same item tooltip the recap overlay shows, drawn at four times
 * Minecraft's GUI pixel on a transparent background, ready for Discord or a thumbnail.
 */
public final class RecapCard {
	public static final int SCALE = 4;
	private static final int U = SCALE;
	private static final int MARGIN = 4 * U;
	private static final int PAD = 4 * U;
	private static final int LINE = 10 * U;
	private static final int FIRST_GAP = 2 * U;

	private static final int[] COLOURS = {
			0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
			0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

	private static final Font FONT = font();

	private RecapCard() {
	}

	public static BufferedImage render(JsonObject z) {
		List<String> lines = Boards.tooltip(z);

		BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		Graphics2D pg = probe.createGraphics();
		pg.setFont(FONT);
		FontMetrics metrics = pg.getFontMetrics();
		int textWidth = 0;
		for (String line : lines) {
			textWidth = Math.max(textWidth, width(metrics, line));
		}
		pg.dispose();

		int boxW = snap(textWidth + 2 * PAD + 2 * U);
		int boxH = snap(lines.size() * LINE + FIRST_GAP + PAD + 3 * U);
		BufferedImage image = new BufferedImage(boxW + 2 * MARGIN, boxH + 2 * MARGIN, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
		g.setFont(FONT);

		int x = MARGIN;
		int y = MARGIN;
		g.setColor(new Color(16, 0, 16, 240));
		g.fillRect(x, y, boxW, boxH);
		g.setPaint(new GradientPaint(0, y + U, new Color(0x5000FF), 0, y + boxH - U, new Color(0x28007F)));
		g.fillRect(x + U, y + U, boxW - 2 * U, U);
		g.fillRect(x + U, y + boxH - 2 * U, boxW - 2 * U, U);
		g.fillRect(x + U, y + U, U, boxH - 2 * U);
		g.fillRect(x + boxW - 2 * U, y + U, U, boxH - 2 * U);

		int baseline = y + PAD + 7 * U;
		for (int n = 0; n < lines.size(); n++) {
			draw(g, metrics, lines.get(n), x + PAD, baseline);
			baseline += LINE + (n == 0 ? FIRST_GAP : 0);
		}
		g.dispose();
		return image;
	}

	/** Draws Minecraft-formatted text: colour codes, bold as a second copy one pixel right, the drop shadow. */
	private static void draw(Graphics2D g, FontMetrics metrics, String text, int x, int baseline) {
		int colour = 0xFFFFFF;
		boolean bold = false;
		int cursor = x;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '§' && i + 1 < text.length()) {
				int code = Character.digit(text.charAt(++i), 16);
				if (code >= 0) {
					colour = COLOURS[code];
					bold = false;
				} else if (Character.toLowerCase(text.charAt(i)) == 'l') {
					bold = true;
				}
				continue;
			}
			String glyph = String.valueOf(c);
			Color shadow = new Color((colour & 0xFCFCFC) >> 2);
			g.setColor(shadow);
			g.drawString(glyph, cursor + U, baseline + U);
			if (bold) {
				g.drawString(glyph, cursor + 2 * U, baseline + U);
			}
			g.setColor(new Color(colour));
			g.drawString(glyph, cursor, baseline);
			if (bold) {
				g.drawString(glyph, cursor + U, baseline);
			}
			cursor += metrics.charWidth(c) + (bold ? U : 0);
		}
	}

	private static int width(FontMetrics metrics, String text) {
		int w = 0;
		boolean bold = false;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '§' && i + 1 < text.length()) {
				char code = Character.toLowerCase(text.charAt(++i));
				bold = code == 'l' || (bold && Character.digit(code, 16) < 0);
				continue;
			}
			w += metrics.charWidth(c) + (bold ? U : 0);
		}
		return w + U;
	}

	private static int snap(int px) {
		return (px + U - 1) / U * U;
	}

	private static Font font() {
		try (InputStream in = RecapCard.class.getResourceAsStream("/assets/rainsstreamkit/fonts/Monocraft.ttf")) {
			if (in != null) {
				return Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(8f * U);
			}
		} catch (IOException | FontFormatException e) {
			// Fall through to a system monospace; the card stays readable, only less blocky.
		}
		return new Font(Font.MONOSPACED, Font.PLAIN, 8 * U);
	}
}
