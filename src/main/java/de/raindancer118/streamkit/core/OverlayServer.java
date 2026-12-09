package de.raindancer118.streamkit.core;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * The overlays OBS loads as Browser Sources, served from inside the game.
 *
 * <p>Bound to loopback only: nothing on the network can read the stats or reach the files.
 * {@code /overlay/<view>} serves the page, {@code /api/state} the JSON, {@code /api/events} pushes
 * changes as Server-Sent Events, {@code /files/} serves the recap images.
 */
public final class OverlayServer implements AutoCloseable {
	private static final Map<String, String> TYPES = Map.of(
			"html", "text/html; charset=utf-8",
			"css", "text/css; charset=utf-8",
			"js", "text/javascript; charset=utf-8",
			"ttf", "font/ttf",
			"png", "image/png",
			"svg", "image/svg+xml",
			"json", "application/json");

	private final HttpServer server;
	private final ExecutorService pool = Executors.newCachedThreadPool(r -> {
		Thread t = new Thread(r, "streamkit-http");
		t.setDaemon(true);
		return t;
	});
	private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "streamkit-sse");
		t.setDaemon(true);
		return t;
	});
	private final StateHub hub;
	private final Path files;

	public OverlayServer(StateHub hub, Path files, int port) throws IOException {
		this.hub = hub;
		this.files = files.toAbsolutePath().normalize();
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
		server.setExecutor(pool);
		server.createContext("/", this::page);
		server.createContext("/api/state", ex -> send(ex, 200, "application/json", hub.state().toString().getBytes(StandardCharsets.UTF_8)));
		server.createContext("/api/events", this::events);
		server.createContext("/api/demo", ex -> send(ex, 200, "application/json", hub.demo().toString().getBytes(StandardCharsets.UTF_8)));
		server.createContext("/files/", this::file);
		server.start();
		// Keeps OBS's browser from timing out an idle stream between games.
		heartbeat.scheduleAtFixedRate(() -> hub.event("ping", new com.google.gson.JsonObject()), 15, 15, TimeUnit.SECONDS);
	}

	/** A generated PNG at {@code path}, from the query parameters; null answers 404. */
	public void image(String path, Function<Map<String, String>, byte[]> render) {
		server.createContext(path, ex -> {
			byte[] png = render.apply(query(ex.getRequestURI().getRawQuery()));
			if (png == null) {
				send(ex, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8));
			} else {
				send(ex, 200, "image/png", png);
			}
		});
	}

	static Map<String, String> query(String raw) {
		Map<String, String> out = new HashMap<>();
		if (raw == null) {
			return out;
		}
		for (String pair : raw.split("&")) {
			int eq = pair.indexOf('=');
			if (eq > 0) {
				out.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8), URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
			}
		}
		return out;
	}

	public int port() {
		return server.getAddress().getPort();
	}

	public String url(String view) {
		return "http://127.0.0.1:" + port() + "/overlay/" + view;
	}

	private void page(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();
		String resource;
		if (path.equals("/") || path.equals("/index.html")) {
			resource = "index.html";
		} else if (path.startsWith("/overlay/")) {
			resource = "overlay.html";
		} else if (path.startsWith("/assets/") && !path.contains("..")) {
			resource = path.substring("/assets/".length());
		} else {
			send(ex, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8));
			return;
		}
		String location = resource.endsWith(".ttf") ? "/assets/rainsstreamkit/fonts/" + resource : "/assets/rainsstreamkit/web/" + resource;
		try (InputStream in = OverlayServer.class.getResourceAsStream(location)) {
			if (in == null) {
				send(ex, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8));
				return;
			}
			send(ex, 200, type(resource), in.readAllBytes());
		}
	}

	private void file(HttpExchange ex) throws IOException {
		Path target = files.resolve(ex.getRequestURI().getPath().substring("/files/".length())).normalize();
		if (!target.startsWith(files) || !Files.isRegularFile(target)) {
			send(ex, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8));
			return;
		}
		send(ex, 200, type(target.getFileName().toString()), Files.readAllBytes(target));
	}

	private void events(HttpExchange ex) throws IOException {
		ex.getResponseHeaders().add("Content-Type", "text/event-stream");
		ex.getResponseHeaders().add("Cache-Control", "no-cache");
		ex.sendResponseHeaders(200, 0);
		OutputStream out = ex.getResponseBody();
		Object lock = new Object();
		AutoCloseable[] subscription = new AutoCloseable[1];
		subscription[0] = hub.subscribe(frame -> {
			synchronized (lock) {
				try {
					out.write(frame.getBytes(StandardCharsets.UTF_8));
					out.flush();
				} catch (IOException e) {
					ex.close();
					throw new UncheckedIOException(e);
				}
			}
		});
		// The exchange stays open; the hub drops the listener when a write fails.
	}

	private static String type(String name) {
		int dot = name.lastIndexOf('.');
		return TYPES.getOrDefault(dot < 0 ? "" : name.substring(dot + 1), "application/octet-stream");
	}

	private static void send(HttpExchange ex, int status, String type, byte[] body) throws IOException {
		ex.getResponseHeaders().add("Content-Type", type);
		ex.getResponseHeaders().add("Cache-Control", "no-store");
		ex.sendResponseHeaders(status, body.length);
		try (OutputStream out = ex.getResponseBody()) {
			out.write(body);
		}
	}

	@Override
	public void close() {
		heartbeat.shutdownNow();
		server.stop(0);
		pool.shutdownNow();
	}
}
