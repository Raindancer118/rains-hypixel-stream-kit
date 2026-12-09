package de.raindancer118.streamkit.core;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Writes the raw text a game showed (chat, action bar, titles, sidebar) as JSON lines, one file per
 * game. This is how a changed Hypixel message gets noticed and fixed instead of guessed.
 */
public final class Recorder {
	private static final int KEEP = 30;
	private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

	private final Path dir;
	private Path file;
	private long startMs;

	public Recorder(Path dir) {
		this.dir = dir;
	}

	public synchronized void start(String label, long now) {
		startMs = now;
		file = dir.resolve(LocalDateTime.now().format(NAME) + "_" + label.replaceAll("[^A-Za-z0-9_-]", "") + ".jsonl");
		prune();
	}

	public synchronized void stop() {
		file = null;
	}

	public synchronized boolean recording() {
		return file != null;
	}

	public synchronized void write(String kind, String value, long now) {
		if (file == null) {
			return;
		}
		JsonObject line = new JsonObject();
		line.addProperty("t", now - startMs);
		line.addProperty("k", kind);
		line.addProperty("v", value);
		try {
			Files2.appendLine(file, line.toString());
		} catch (IOException e) {
			file = null;
		}
	}

	private void prune() {
		if (!Files.isDirectory(dir)) {
			return;
		}
		try (Stream<Path> files = Files.list(dir)) {
			List<Path> old = files.filter(p -> p.toString().endsWith(".jsonl"))
					.sorted(Comparator.comparing(Path::getFileName).reversed())
					.skip(KEEP - 1)
					.toList();
			for (Path p : old) {
				Files.deleteIfExists(p);
			}
		} catch (IOException ignored) {
			// Old recordings piling up is harmless.
		}
	}
}
