package de.raindancer118.streamkit.core;

import com.google.gson.JsonObject;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * What the overlays see: one JSON object with a key per module, plus one-off events (a clip was
 * saved, a recap is ready). Listeners get Server-Sent-Events frames.
 */
public final class StateHub {
	private final JsonObject state = new JsonObject();
	private final List<Consumer<String>> listeners = new CopyOnWriteArrayList<>();
	private volatile JsonObject demo = new JsonObject();

	public void put(String key, JsonObject value) {
		String frame;
		synchronized (state) {
			state.add(key, value);
			frame = frame("state", state);
		}
		broadcast(frame);
	}

	public void remove(String key) {
		String frame;
		synchronized (state) {
			if (state.remove(key) == null) {
				return;
			}
			frame = frame("state", state);
		}
		broadcast(frame);
	}

	public JsonObject state() {
		synchronized (state) {
			return state.deepCopy();
		}
	}

	public void event(String type, JsonObject payload) {
		broadcast(frame(type, payload));
	}

	/** The listener first gets the whole state, then every change. */
	public AutoCloseable subscribe(Consumer<String> listener) {
		String first;
		synchronized (state) {
			first = frame("state", state);
		}
		listener.accept(first);
		listeners.add(listener);
		return () -> listeners.remove(listener);
	}

	/** Sample state for placing the sources in OBS ({@code ?demo}), built by the modules from canned games. */
	public void setDemo(JsonObject sample) {
		demo = sample.deepCopy();
	}

	public JsonObject demo() {
		return demo.deepCopy();
	}

	public int listeners() {
		return listeners.size();
	}

	private void broadcast(String frame) {
		for (Consumer<String> listener : listeners) {
			try {
				listener.accept(frame);
			} catch (RuntimeException e) {
				listeners.remove(listener);
			}
		}
	}

	private static String frame(String event, JsonObject data) {
		return "event: " + event + "\ndata: " + data + "\n\n";
	}
}
