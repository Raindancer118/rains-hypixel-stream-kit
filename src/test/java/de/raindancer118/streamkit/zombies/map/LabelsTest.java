package de.raindancer118.streamkit.zombies.map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LabelsTest {
	@Test
	void labelsThatWouldOverlapMoveApartAndOthersStay() {
		Labels labels = new Labels(10);
		assertThat(labels.place(0, 0, 50)).isEqualTo(0);
		assertThat(labels.place(30, 2, 40)).isEqualTo(12);
		assertThat(labels.place(20, 4, 40)).isEqualTo(24);
		assertThat(labels.place(200, 0, 40)).isEqualTo(0);
	}

	@Test
	void whenThereIsNoRoomLeftTheLabelKeepsItsPlace() {
		Labels labels = new Labels(10);
		for (int y = -40; y <= 40; y += 10) {
			labels.place(0, y, 50);
		}
		assertThat(labels.place(0, 0, 50)).isEqualTo(0);
	}
}
