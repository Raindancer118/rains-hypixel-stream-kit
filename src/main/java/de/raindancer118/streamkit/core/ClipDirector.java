package de.raindancer118.streamkit.core;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Turns "that was a moment" into replay-buffer saves, at most one per cooldown.
 *
 * <p>A moment inside the cooldown waits instead of being dropped: the replay buffer still holds it
 * when the cooldown ends, as long as the buffer is longer than the cooldown. Everything that piles up
 * meanwhile goes into that one save.
 */
public final class ClipDirector {
	public record Clip(String reason, List<String> labels, long atMs, String path, String error) {
	}

	private record Request(String reason, String label, long dueMs) {
	}

	private final Supplier<CompletableFuture<String>> saver;
	private final LongSupplier clock;
	private volatile long cooldownMs;
	private final Consumer<Clip> listener;
	private final List<Request> queue = new ArrayList<>();
	private long lastSave = Long.MIN_VALUE / 2;
	private volatile boolean enabled = true;

	public ClipDirector(Supplier<CompletableFuture<String>> saver, LongSupplier clock, long cooldownMs, Consumer<Clip> listener) {
		this.saver = saver;
		this.clock = clock;
		this.cooldownMs = cooldownMs;
		this.listener = listener;
	}

	public void setCooldownMs(long cooldownMs) {
		this.cooldownMs = cooldownMs;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public synchronized void request(String reason, String label, long delayMs) {
		if (enabled) {
			queue.add(new Request(reason, label, clock.getAsLong() + delayMs));
		}
	}

	/** The hotkey: always honoured, cooldown or not. */
	public synchronized void manual() {
		lastSave = Long.MIN_VALUE / 2;
		queue.add(new Request("manual", "Saved by hand", clock.getAsLong()));
	}

	public synchronized void tick() {
		long now = clock.getAsLong();
		if (queue.isEmpty() || now - lastSave < cooldownMs) {
			return;
		}
		List<Request> due = queue.stream().filter(r -> r.dueMs() <= now).toList();
		if (due.isEmpty()) {
			return;
		}
		queue.removeAll(due);
		lastSave = now;
		String reason = due.getFirst().reason();
		List<String> labels = due.stream().map(Request::label).toList();
		CompletableFuture<String> save;
		try {
			save = saver.get();
		} catch (RuntimeException e) {
			save = CompletableFuture.failedFuture(e);
		}
		save.whenComplete((path, error) -> listener.accept(new Clip(reason, labels, now, path,
				error == null ? null : message(error))));
	}

	private static String message(Throwable error) {
		Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
		return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
	}
}
