package de.raindancer118.streamkit.zombies.map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CalloutsTest {
	@Test
	void aLabelSitsLevelWithItsRoomWhenThereIsSpace() {
		assertThat(Callouts.stack(new int[]{50, 120}, 10, 0, 200)).containsExactly(45, 115);
	}

	@Test
	void crowdedLabelsStackDownInTheOrderOfTheirRooms() {
		assertThat(Callouts.stack(new int[]{52, 50, 55}, 10, 0, 200)).containsExactly(55, 45, 65);
	}

	@Test
	void labelsPushedPastTheBottomMoveUpInstead() {
		assertThat(Callouts.stack(new int[]{195, 196, 198}, 10, 0, 200)).containsExactly(170, 180, 190);
	}

	@Test
	void theTopStaysInsideTheBoxToo() {
		assertThat(Callouts.stack(new int[]{0}, 10, 0, 200)).containsExactly(0);
	}
}
