package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The end-of-game card as a 1200×675 PNG (16:9, what Discord and X show uncropped). Same layout and
 * colours as the recap overlay, so the picture and the stream look alike.
 */
public final class RecapCard {
	public static final int WIDTH = 1200;
	public static final int HEIGHT = 675;

	private static final Color BASE = new Color(0x0C0E11);
	private static final Color LINE = new Color(255, 255, 255, 26);
	private static final Color SURFACE = new Color(255, 255, 255, 14);
	private static final Color TEXT = new Color(0xEEF1F4);
	private static final Color MUTED = new Color(0x8A949F);
	private static final Color ROUND = new Color(0xE5484D);
	private static final Color GOLD = new Color(0xF0B429);

	private static final Font CONDENSED = font("BarlowCondensed-SemiBold.ttf");
	private static final Font BODY = font("Barlow-Medium.ttf");

	private RecapCard() {
	}

	public static BufferedImage render(JsonObject z) {
		BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g.setColor(BASE);
		g.fillRect(0, 0, WIDTH, HEIGHT);

		JsonObject acc = z.getAsJsonObject("accuracy");
		JsonObject gold = z.getAsJsonObject("gold");
		JsonObject survival = z.getAsJsonObject("survival");
		int pad = 48;

		// Head: where, what happened, how long.
		String where = str(z, "map") + " · " + str(z, "difficulty");
		text(g, BODY, 22, MUTED, where, pad, 70);
		if (z.has("newBest") && z.get("newBest").getAsBoolean()) {
			int w = width(g, BODY, 22, where + " · ");
			text(g, BODY, 22, ROUND, "New best", pad + w, 70);
			text(g, BODY, 22, MUTED, " · ", pad + width(g, BODY, 22, where), 70);
		}
		String result = z.get("won").getAsBoolean() ? "Won" : "Round " + z.get("round").getAsInt();
		text(g, CONDENSED, 104, TEXT, result, pad - 4, 166);
		long duration = z.has("endEpochMs") && z.has("zeroEpochMs")
				? z.get("endEpochMs").getAsLong() - z.get("zeroEpochMs").getAsLong() : z.get("elapsedMs").getAsLong();
		rightText(g, BODY, 22, MUTED, "Time", WIDTH - pad, 116);
		rightText(g, CONDENSED, 60, TEXT, clock(duration), WIDTH - pad, 166);
		line(g, 0, 198, WIDTH, 198);

		// Five figures.
		int shots = acc.get("shots").getAsInt();
		int hits = acc.get("hits").getAsInt();
		String[][] kpis = {
				{"Accuracy", pct(hits, shots)},
				{"Headshots", pct(acc.get("headshots").getAsInt(), hits)},
				{"Gold earned", String.format(Locale.US, "%,d", gold.get("earned").getAsInt())},
				{"Downs", String.valueOf(survival.get("downs").getAsInt())},
				{"Revives", String.valueOf(survival.get("revivesGiven").getAsInt())},
		};
		int cell = WIDTH / kpis.length;
		for (int i = 0; i < kpis.length; i++) {
			int x = i * cell;
			if (i > 0) {
				line(g, x, 198, x, 330);
			}
			text(g, BODY, 20, MUTED, kpis[i][0], x + pad, 240);
			text(g, CONDENSED, 64, i == 2 ? GOLD : TEXT, kpis[i][1], x + pad - 2, 306);
		}
		line(g, 0, 330, WIDTH, 330);

		// Round times, the slowest in red, and accuracy per gun.
		int top = 330;
		int bottom = HEIGHT - 64;
		line(g, WIDTH / 2, top, WIDTH / 2, bottom);
		roundBars(g, z.getAsJsonArray("splits"), pad, top + 30, WIDTH / 2 - pad * 2, bottom - top - 60);
		guns(g, acc.getAsJsonArray("byWeapon"), WIDTH / 2 + pad, top + 30, WIDTH / 2 - pad * 2);

		line(g, 0, bottom, WIDTH, bottom);
		text(g, BODY, 18, MUTED, str(z, "player") + " · " + LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)), pad, HEIGHT - 26);
		rightText(g, BODY, 18, MUTED, "Rain's Hypixel Stream Kit", WIDTH - pad, HEIGHT - 26);
		g.dispose();
		return image;
	}

	private static void roundBars(Graphics2D g, JsonArray splits, int x, int y, int w, int h) {
		long longest = 1;
		int slowest = -1;
		for (int i = 0; i < splits.size(); i++) {
			long ms = splits.get(i).getAsJsonObject().get("ms").getAsLong();
			if (ms > longest) {
				longest = ms;
				slowest = i;
			}
		}
		String heading = slowest < 0 ? "Round times"
				: "Round times, slowest R" + splits.get(slowest).getAsJsonObject().get("round").getAsInt()
				+ " " + clock(longest);
		text(g, BODY, 20, MUTED, heading, x, y + 6);
		int chartTop = y + 30;
		int chartH = h - 30;
		if (splits.isEmpty()) {
			text(g, BODY, 20, MUTED, "No finished rounds", x, chartTop + 30);
			return;
		}
		double gap = splits.size() > 30 ? 1 : 3;
		double bar = (w - gap * (splits.size() - 1)) / splits.size();
		for (int i = 0; i < splits.size(); i++) {
			long ms = splits.get(i).getAsJsonObject().get("ms").getAsLong();
			double bh = Math.max(3, chartH * (double) ms / longest);
			g.setColor(i == slowest ? ROUND : new Color(0xD9DDE2));
			g.fill(new RoundRectangle2D.Double(x + i * (bar + gap), chartTop + chartH - bh, Math.max(1, bar), bh, 2, 2));
		}
	}

	private static void guns(Graphics2D g, JsonArray weapons, int x, int y, int w) {
		text(g, BODY, 20, MUTED, "Guns", x, y + 6);
		List<JsonObject> list = new ArrayList<>();
		for (JsonElement e : weapons) {
			list.add(e.getAsJsonObject());
		}
		list.sort((a, b) -> b.get("shots").getAsInt() - a.get("shots").getAsInt());
		if (list.isEmpty()) {
			text(g, BODY, 20, MUTED, "No shots tracked", x, y + 60);
			return;
		}
		int row = y + 52;
		for (JsonObject gun : list.subList(0, Math.min(4, list.size()))) {
			int shots = gun.get("shots").getAsInt();
			int hits = gun.get("hits").getAsInt();
			text(g, BODY, 22, TEXT, gun.get("name").getAsString(), x, row);
			rightText(g, CONDENSED, 30, TEXT, pct(hits, shots), x + w, row + 2);
			g.setColor(SURFACE);
			g.fillRect(x, row + 12, w, 6);
			g.setColor(TEXT);
			g.fillRect(x, row + 12, shots == 0 ? 0 : (int) Math.round(w * (double) hits / shots), 6);
			row += 58;
		}
	}

	private static void line(Graphics2D g, int x1, int y1, int x2, int y2) {
		g.setColor(LINE);
		g.setStroke(new BasicStroke(1.5f));
		g.drawLine(x1, y1, x2, y2);
	}

	private static void text(Graphics2D g, Font font, float size, Color color, String s, int x, int y) {
		g.setFont(font.deriveFont(size));
		g.setColor(color);
		g.drawString(s, x, y);
	}

	private static void rightText(Graphics2D g, Font font, float size, Color color, String s, int right, int y) {
		text(g, font, size, color, s, right - width(g, font, size, s), y);
	}

	private static int width(Graphics2D g, Font font, float size, String s) {
		FontMetrics m = g.getFontMetrics(font.deriveFont(size));
		return m.stringWidth(s);
	}

	private static String str(JsonObject o, String key) {
		return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
	}

	static String pct(int part, int whole) {
		return whole > 0 ? Math.round(part * 100.0 / whole) + "%" : "–";
	}

	static String clock(long ms) {
		if (ms < 0) {
			return "–";
		}
		long s = ms / 1000;
		long h = s / 3600;
		long m = (s / 60) % 60;
		long sec = s % 60;
		return h > 0 ? String.format("%d:%02d:%02d", h, m, sec) : String.format("%d:%02d.%d", m, sec, (ms / 100) % 10);
	}

	private static Font font(String file) {
		try (InputStream in = RecapCard.class.getResourceAsStream("/assets/rainsstreamkit/fonts/" + file)) {
			if (in == null) {
				throw new IllegalStateException("Missing font " + file);
			}
			return Font.createFont(Font.TRUETYPE_FONT, in);
		} catch (IOException | FontFormatException e) {
			return new Font(Font.SANS_SERIF, Font.PLAIN, 12);
		}
	}
}
