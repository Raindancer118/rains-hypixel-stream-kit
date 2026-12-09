package de.raindancer118.streamkit.core;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class OverlayServerTest {
	@TempDir
	Path dir;

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

	private HttpResponse<String> get(OverlayServer server, String path) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path)).build(),
				HttpResponse.BodyHandlers.ofString());
	}

	@Test
	void servesTheOverlayPagesStateAndAssets() throws Exception {
		StateHub hub = new StateHub();
		JsonObject zombies = new JsonObject();
		zombies.addProperty("round", 7);
		hub.put("zombies", zombies);
		try (OverlayServer server = new OverlayServer(hub, dir, 0)) {
			assertThat(get(server, "/overlay/stats").body()).contains("<html");
			assertThat(get(server, "/").body()).contains("Browser Source").contains("\"stats\"");
			assertThat(get(server, "/assets/overlay.css").statusCode()).isEqualTo(200);
			assertThat(get(server, "/assets/overlay.js").statusCode()).isEqualTo(200);
			assertThat(get(server, "/assets/Monocraft.ttf").headers().firstValue("Content-Type")).contains("font/ttf");
			assertThat(get(server, "/api/state").body()).contains("\"round\":7");
			hub.setDemo(zombies);
			assertThat(get(server, "/api/demo").body()).contains("\"round\":7");
		}
	}

	@Test
	void servesGeneratedImagesFromTheirQuery() throws Exception {
		try (OverlayServer server = new OverlayServer(new StateHub(), dir, 0)) {
			server.image("/api/map.png", q -> "Bad Blood".equals(q.get("map")) && "64".equals(q.get("floor")) ? new byte[]{1, 2, 3} : null);
			HttpResponse<String> hit = get(server, "/api/map.png?map=Bad%20Blood&floor=64");
			assertThat(hit.statusCode()).isEqualTo(200);
			assertThat(hit.headers().firstValue("Content-Type")).contains("image/png");
			assertThat(get(server, "/api/map.png?map=Prison&floor=64").statusCode()).isEqualTo(404);
		}
	}

	@Test
	void pushesChangesOverServerSentEvents() throws Exception {
		StateHub hub = new StateHub();
		try (OverlayServer server = new OverlayServer(hub, dir, 0)) {
			HttpResponse<java.io.InputStream> stream = http.send(
					HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + "/api/events")).build(),
					HttpResponse.BodyHandlers.ofInputStream());
			BufferedReader reader = new BufferedReader(new InputStreamReader(stream.body(), StandardCharsets.UTF_8));
			assertThat(reader.readLine()).isEqualTo("event: state");
			reader.readLine();
			reader.readLine();

			CompletableFuture<String> next = CompletableFuture.supplyAsync(() -> {
				try {
					String line;
					while ((line = reader.readLine()) != null) {
						if (line.startsWith("data:") && line.contains("clip")) {
							return line;
						}
					}
					return null;
				} catch (Exception e) {
					throw new RuntimeException(e);
				}
			});
			JsonObject clip = new JsonObject();
			clip.addProperty("label", "clip saved");
			hub.event("clip", clip);
			assertThat(next.get(5, TimeUnit.SECONDS)).contains("clip saved");
		}
	}

	@Test
	void filesStayInsideTheirFolder() throws Exception {
		Files.writeString(dir.resolve("recap.png"), "png");
		Files.writeString(dir.getParent().resolve("secret.txt"), "nope");
		try (OverlayServer server = new OverlayServer(new StateHub(), dir, 0)) {
			assertThat(get(server, "/files/recap.png").statusCode()).isEqualTo(200);
			assertThat(get(server, "/files/../secret.txt").statusCode()).isEqualTo(404);
			assertThat(get(server, "/files/%2e%2e/secret.txt").statusCode()).isEqualTo(404);
		}
	}

	@Test
	void listensOnLoopbackOnly() throws Exception {
		try (OverlayServer server = new OverlayServer(new StateHub(), dir, 0)) {
			assertThat(server.url("stats")).startsWith("http://127.0.0.1:");
		}
	}
}
