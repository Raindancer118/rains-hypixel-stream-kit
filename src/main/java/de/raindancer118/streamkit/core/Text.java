package de.raindancer118.streamkit.core;

import java.util.regex.Pattern;

public final class Text {
	private static final Pattern FORMATTING = Pattern.compile("§.");

	private Text() {
	}

	/** Hypixel's legacy colour codes survive ViaVersion inside plain strings; they never carry meaning here. */
	public static String plain(String text) {
		return text == null ? "" : FORMATTING.matcher(text).replaceAll("").trim();
	}

	public static int parseInt(String digits) {
		return Integer.parseInt(digits.replace(",", "").trim());
	}
}
