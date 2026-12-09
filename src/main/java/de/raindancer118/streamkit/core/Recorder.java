package de.raindancer118.streamkit.core;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

/**
 * Writes what a game showed and sent (chat, titles, sidebar, packets, the held gun) as gzipped JSON lines, one file
 * per game. This is how a changed Hypixel message gets noticed and fixed instead of guessed. Packets arrive on the
 * network thread, so every method locks.
 */
public final class Recorder {
	private static final int KEEP = 30;
	private static final long FLUSH_MS = 1000;
	private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

	private final Path dir;
	private Writer out;
	private long startMs;
	private long flushedMs;

	public Recorder(Path dir) {
		this.dir = dir;
	}

	public synchronized void start(String label, long now) {
		stop();
		startMs = flushedMs = now;
		prune();
		Path file = dir.resolve(LocalDateTime.now().format(NAME) + "_" + label.replaceAll("[^A-Za-z0-9_-]", "") + ".jsonl.gz");
		try {
			Files.createDirectories(dir);
			out = new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(file), 1 << 16, true), StandardCharsets.UTF_8);
		} catch (IOException e) {
			out = null;
		}
	}

	public synchronized void stop() {
		if (out != null) {
			try {
				out.close();
			} catch (IOException ignored) {
				// what was flushed is kept
			}
			out = null;
		}
	}

	public synchronized boolean recording() {
		return out != null;
	}

	public synchronized void write(String kind, String value, long now) {
		if (out == null) {
			return;
		}
		JsonObject line = new JsonObject();
		line.addProperty("t", now - startMs);
		line.addProperty("k", kind);
		line.addProperty("v", value);
		try {
			out.write(line.toString());
			out.write('\n');
		} catch (IOException e) {
			stop();
		}
	}

	/** Flushes at most once a second, so a crash loses little and compression still works. */
	public synchronized void flushIfDue(long now) {
		if (out == null || now - flushedMs < FLUSH_MS) {
			return;
		}
		flushedMs = now;
		try {
			out.flush();
		} catch (IOException e) {
			stop();
		}
	}

	private void prune() {
		if (!Files.isDirectory(dir)) {
			return;
		}
		try (Stream<Path> files = Files.list(dir)) {
			List<Path> old = files.filter(p -> p.toString().endsWith(".jsonl") || p.toString().endsWith(".jsonl.gz"))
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
