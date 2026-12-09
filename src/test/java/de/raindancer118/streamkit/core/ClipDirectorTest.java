package de.raindancer118.streamkit.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

class ClipDirectorTest {
	private long now;
	private int saves;
	private final List<ClipDirector.Clip> done = new ArrayList<>();
	private ClipDirector director;

	@BeforeEach
	void setUp() {
		now = 0;
		director = new ClipDirector(() -> {
			saves++;
			return CompletableFuture.completedFuture("/clips/replay-" + saves + ".mkv");
		}, () -> now, 20_000, done::add);
	}

	@Test
	void aRequestSavesAfterItsDelay() {
		director.request("close-call", "Survived on 1 heart", 3_000);
		director.tick();
		assertThat(saves).isZero();
		now = 3_000;
		director.tick();
		assertThat(saves).isEqualTo(1);
		assertThat(done).singleElement().satisfies(c -> {
			assertThat(c.labels()).containsExactly("Survived on 1 heart");
			assertThat(c.path()).isEqualTo("/clips/replay-1.mkv");
			assertThat(c.error()).isNull();
		});
	}

	@Test
	void momentsDuringTheCooldownWaitAndShareOneClip() {
		director.request("a", "first", 0);
		director.tick();
		now = 5_000;
		director.request("b", "second", 0);
		now = 6_000;
		director.request("c", "third", 0);
		director.tick();
		assertThat(saves).isEqualTo(1);

		now = 20_000;
		director.tick();
		assertThat(saves).isEqualTo(2);
		assertThat(done.get(1).labels()).containsExactly("second", "third");
	}

	@Test
	void disabledDropsRequestsButManualStillWorks() {
		director.setEnabled(false);
		director.request("close-call", "x", 0);
		director.tick();
		assertThat(saves).isZero();
		director.manual();
		director.tick();
		assertThat(saves).isEqualTo(1);
	}

	@Test
	void aFailedSaveIsReportedNotThrown() {
		director = new ClipDirector(() -> CompletableFuture.failedFuture(new IllegalStateException("Replay buffer is off")),
				() -> now, 20_000, done::add);
		director.request("a", "x", 0);
		director.tick();
		assertThat(done).singleElement().satisfies(c -> assertThat(c.error()).contains("Replay buffer is off"));
	}
}
