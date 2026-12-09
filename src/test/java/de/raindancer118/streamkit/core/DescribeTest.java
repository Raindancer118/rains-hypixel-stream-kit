package de.raindancer118.streamkit.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class DescribeTest {
	record Slot(int id, String name, List<Integer> counts) {
	}

	/** Like most packets: a plain class without a toString of its own. */
	static final class Plain {
		static final int IGNORED = 7;
		private final int entity = 42;
		private final Optional<String> label = Optional.of("Door");
		private final byte[] blob = new byte[300];
	}

	static final class Pretty {
		@Override
		public String toString() {
			return "pretty";
		}
	}

	@Test
	void recordsListTheirComponents() {
		assertThat(Describe.of(new Slot(3, "Rifle", List.of(1, 2)), o -> null))
				.isEqualTo("Slot{id=3, name=Rifle, counts=[1, 2]}");
	}

	@Test
	void plainClassesShowTheirFieldsButNotStaticsAndBlobsOnlyAsASize() {
		assertThat(Describe.of(new Plain(), o -> null)).isEqualTo("Plain{entity=42, label=Door, blob=<300 bytes>}");
	}

	@Test
	void anOwnToStringWins() {
		assertThat(Describe.of(new Pretty(), o -> null)).isEqualTo("pretty");
	}

	@Test
	void specialFormattersTakePrecedence() {
		assertThat(Describe.of(new Slot(1, "x", List.of()), o -> o instanceof String s ? "'" + s + "'" : null))
				.isEqualTo("Slot{id=1, name='x', counts=[]}");
	}

	@Test
	void mapsAndLongListsStayReadableAndBounded() {
		assertThat(Describe.of(Map.of("a", 1), o -> null)).isEqualTo("{a=1}");
		String many = Describe.of(java.util.stream.IntStream.range(0, 500).boxed().toList(), o -> null);
		assertThat(many).endsWith("…+436]").hasSizeLessThan(400);
	}

	@Test
	void cyclesAndDepthAreCut() {
		Object[] self = new Object[1];
		self[0] = self;
		assertThat(Describe.of(self, o -> null)).contains("…");
	}
}
