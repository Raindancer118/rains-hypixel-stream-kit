package de.raindancer118.streamkit.core.obs;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Just enough of obs-websocket v5 (built into OBS 28+) to save, start and query the replay buffer.
 *
 * <p>Scenes, sources and recording are deliberately out of reach: the mod only ever asks OBS for a
 * clip. Connects on first use and reconnects after OBS restarts.
 */
public final class ObsClient implements AutoCloseable {
	private static final int OP_HELLO = 0;
	private static final int OP_IDENTIFY = 1;
	private static final int OP_IDENTIFIED = 2;
	private static final int OP_EVENT = 5;
	private static final int OP_REQUEST = 6;
	private static final int OP_RESPONSE = 7;
	/** EventSubscription.Outputs: brings ReplayBufferSaved with the file path. */
	private static final int SUBSCRIBE_OUTPUTS = 1 << 6;
	private static final long TIMEOUT_S = 5;

	private final String host;
	private final int port;
	private final String password;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(TIMEOUT_S)).build();
	private final Map<String, CompletableFuture<JsonObject>> requests = new ConcurrentHashMap<>();
	private volatile CompletableFuture<String> nextSavedPath;
	private volatile CompletableFuture<WebSocket> session;

	public ObsClient(String host, int port, String password) {
		this.host = host;
		this.port = port;
		this.password = password == null ? "" : password;
	}

	/** Saves the replay buffer and answers with the file OBS wrote, once OBS says so. */
	public CompletableFuture<String> saveReplayBuffer() {
		CompletableFuture<String> saved = new CompletableFuture<>();
		nextSavedPath = saved;
		return request("SaveReplayBuffer", new JsonObject())
				.thenCompose(ignored -> saved.completeOnTimeout("saved", TIMEOUT_S, TimeUnit.SECONDS));
	}

	public CompletableFuture<Boolean> replayBufferActive() {
		return request("GetReplayBufferStatus", new JsonObject()).thenApply(d -> d.get("outputActive").getAsBoolean());
	}

	public CompletableFuture<Void> startReplayBuffer() {
		return request("StartReplayBuffer", new JsonObject()).thenApply(d -> null);
	}

	public CompletableFuture<JsonObject> request(String type, JsonObject data) {
		return connect().thenCompose(ws -> {
			String id = UUID.randomUUID().toString();
			CompletableFuture<JsonObject> answer = new CompletableFuture<JsonObject>()
					.orTimeout(TIMEOUT_S, TimeUnit.SECONDS);
			requests.put(id, answer);
			answer.whenComplete((r, e) -> requests.remove(id));
			JsonObject d = new JsonObject();
			d.addProperty("requestType", type);
			d.addProperty("requestId", id);
			d.add("requestData", data);
			send(ws, OP_REQUEST, d);
			return answer;
		});
	}

	private synchronized CompletableFuture<WebSocket> connect() {
		CompletableFuture<WebSocket> current = session;
		if (current != null && !current.isCompletedExceptionally()
				&& (!current.isDone() || !current.join().isOutputClosed())) {
			return current;
		}
		CompletableFuture<WebSocket> identified = new CompletableFuture<>();
		session = identified;
		http.newWebSocketBuilder()
				.connectTimeout(Duration.ofSeconds(TIMEOUT_S))
				.buildAsync(URI.create("ws://" + host + ":" + port), new Listener(identified))
				.whenComplete((ws, e) -> {
					if (e != null) {
						identified.completeExceptionally(new IllegalStateException(
								"OBS is not reachable at " + host + ":" + port + " (is the WebSocket server on?)"));
					}
				});
		identified.orTimeout(TIMEOUT_S, TimeUnit.SECONDS).exceptionally(e -> {
			if (e instanceof TimeoutException) {
				identified.completeExceptionally(new IllegalStateException("OBS did not answer"));
			}
			return null;
		});
		return identified;
	}

	private final class Listener implements WebSocket.Listener {
		private final CompletableFuture<WebSocket> identified;
		private final StringBuilder buffer = new StringBuilder();

		Listener(CompletableFuture<WebSocket> identified) {
			this.identified = identified;
		}

		@Override
		public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
			buffer.append(data);
			if (last) {
				String text = buffer.toString();
				buffer.setLength(0);
				try {
					handle(ws, JsonParser.parseString(text).getAsJsonObject());
				} catch (RuntimeException e) {
					identified.completeExceptionally(e);
				}
			}
			ws.request(1);
			return null;
		}

		private void handle(WebSocket ws, JsonObject message) {
			int op = message.get("op").getAsInt();
			JsonObject d = message.getAsJsonObject("d");
			switch (op) {
				case OP_HELLO -> {
					JsonObject identify = new JsonObject();
					identify.addProperty("rpcVersion", 1);
					identify.addProperty("eventSubscriptions", SUBSCRIBE_OUTPUTS);
					if (d.has("authentication")) {
						JsonObject auth = d.getAsJsonObject("authentication");
						identify.addProperty("authentication",
								authentication(password, auth.get("salt").getAsString(), auth.get("challenge").getAsString()));
					}
					send(ws, OP_IDENTIFY, identify);
				}
				case OP_IDENTIFIED -> identified.complete(ws);
				case OP_RESPONSE -> {
					CompletableFuture<JsonObject> answer = requests.get(d.get("requestId").getAsString());
					if (answer == null) {
						return;
					}
					JsonObject status = d.getAsJsonObject("requestStatus");
					if (status.get("result").getAsBoolean()) {
						answer.complete(d.has("responseData") ? d.getAsJsonObject("responseData") : new JsonObject());
					} else {
						String comment = status.has("comment") ? status.get("comment").getAsString() : "code " + status.get("code");
						answer.completeExceptionally(new IllegalStateException(comment));
					}
				}
				case OP_EVENT -> {
					if ("ReplayBufferSaved".equals(d.get("eventType").getAsString())) {
						CompletableFuture<String> saved = nextSavedPath;
						if (saved != null) {
							saved.complete(d.getAsJsonObject("eventData").get("savedReplayPath").getAsString());
						}
					}
				}
				default -> {
				}
			}
		}

		@Override
		public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
			// 4009 is obs-websocket's "authentication failed".
			identified.completeExceptionally(new IllegalStateException(code == 4009
					? "OBS rejected the WebSocket password" : "OBS closed the connection (" + code + ")"));
			requests.values().forEach(r -> r.completeExceptionally(new IllegalStateException("OBS closed the connection")));
			return null;
		}

		@Override
		public void onError(WebSocket ws, Throwable error) {
			identified.completeExceptionally(error);
			requests.values().forEach(r -> r.completeExceptionally(error));
		}
	}

	private static void send(WebSocket ws, int op, JsonObject d) {
		JsonObject message = new JsonObject();
		message.addProperty("op", op);
		message.add("d", d);
		synchronized (ws) {
			ws.sendText(message.toString(), true).join();
		}
	}

	/** obs-websocket v5: base64(sha256(base64(sha256(password + salt)) + challenge)). */
	static String authentication(String password, String salt, String challenge) {
		return sha256Base64(sha256Base64(password + salt) + challenge);
	}

	private static String sha256Base64(String input) {
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
			return Base64.getEncoder().encodeToString(hash);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	@Override
	public void close() {
		CompletableFuture<WebSocket> current = session;
		if (current != null && current.isDone() && !current.isCompletedExceptionally()) {
			current.join().sendClose(WebSocket.NORMAL_CLOSURE, "bye");
		}
	}
}
