package de.raindancer118.streamkit.core.obs;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ObsClientTest {
	@Test
	void savesTheReplayBufferAndReportsTheFile() throws Exception {
		try (FakeObs obs = new FakeObs("hunter2"); ObsClient client = new ObsClient("127.0.0.1", obs.port(), "hunter2")) {
			String path = client.saveReplayBuffer().get(5, TimeUnit.SECONDS);
			assertThat(path).isEqualTo("/videos/Replay 2026-12-09.mkv");
			assertThat(obs.requestTypes).containsExactly("SaveReplayBuffer");
		}
	}

	@Test
	void reusesOneConnection() throws Exception {
		try (FakeObs obs = new FakeObs("pw"); ObsClient client = new ObsClient("127.0.0.1", obs.port(), "pw")) {
			assertThat(client.replayBufferActive().get(5, TimeUnit.SECONDS)).isTrue();
			client.saveReplayBuffer().get(5, TimeUnit.SECONDS);
			assertThat(obs.requestTypes).containsExactly("GetReplayBufferStatus", "SaveReplayBuffer");
		}
	}

	@Test
	void aWrongPasswordSaysSo() throws Exception {
		try (FakeObs obs = new FakeObs("right"); ObsClient client = new ObsClient("127.0.0.1", obs.port(), "wrong")) {
			assertThatThrownBy(() -> client.saveReplayBuffer().join())
					.isInstanceOf(CompletionException.class)
					.hasMessageContaining("password");
		}
	}

	@Test
	void anInactiveReplayBufferIsAClearError() throws Exception {
		try (FakeObs obs = new FakeObs("pw"); ObsClient client = new ObsClient("127.0.0.1", obs.port(), "pw")) {
			obs.replayActive = false;
			assertThatThrownBy(() -> client.saveReplayBuffer().join()).hasMessageContaining("not active");
			client.startReplayBuffer().get(5, TimeUnit.SECONDS);
			assertThat(client.replayBufferActive().get(5, TimeUnit.SECONDS)).isTrue();
		}
	}

	@Test
	void noObsMeansAClearError() {
		try (ObsClient client = new ObsClient("127.0.0.1", 1, "")) {
			assertThatThrownBy(() -> client.saveReplayBuffer().join()).hasMessageContaining("not reachable");
		}
	}

	@Test
	void authenticationMatchesTheProtocol() {
		// Computed independently: base64(sha256(base64(sha256("supersecretpassword" + salt)) + challenge)).
		assertThat(ObsClient.authentication("supersecretpassword", FakeObs.SALT, FakeObs.CHALLENGE))
				.isEqualTo(java.util.Base64.getEncoder().encodeToString(sha(
						java.util.Base64.getEncoder().encodeToString(sha("supersecretpassword" + FakeObs.SALT)) + FakeObs.CHALLENGE)));
	}

	private static byte[] sha(String s) {
		try {
			return java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}
}
