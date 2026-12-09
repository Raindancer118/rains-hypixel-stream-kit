package de.raindancer118.streamkit.zombies;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class RecapCardTest {
	private static JsonObject demo() throws Exception {
		try (var in = RecapCardTest.class.getResourceAsStream("/assets/rainsstreamkit/web/demo.json")) {
			JsonObject z = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("zombies");
			z.addProperty("ended", true);
			z.addProperty("zeroEpochMs", 0L);
			z.addProperty("endEpochMs", z.get("elapsedMs").getAsLong());
			return z;
		}
	}

	@Test
	void rendersTheDemoGameForAHumanToLookAt() throws Exception {
		BufferedImage card = RecapCard.render(demo());
		assertThat(card.getWidth()).isEqualTo(1200);
		assertThat(card.getHeight()).isEqualTo(675);
		// Something besides the background was drawn: the gold figure is gold.
		boolean gold = false;
		for (int x = 480; x < 720 && !gold; x++) {
			for (int y = 250; y < 320 && !gold; y++) {
				gold = (card.getRGB(x, y) & 0xFFFFFF) == 0xF0B429;
			}
		}
		assertThat(gold).isTrue();
		Path out = Path.of("build", "recap-demo.png");
		Files.createDirectories(out.getParent());
		ImageIO.write(card, "png", out.toFile());
	}

	@Test
	void anEmptyGameStillRenders() {
		JsonObject z = JsonParser.parseString("""
				{"map":"Prison","difficulty":"Normal","round":1,"won":false,"elapsedMs":4000,
				 "splits":[],"gold":{"earned":0},"accuracy":{"shots":0,"hits":0,"headshots":0,"byWeapon":[]},
				 "survival":{"downs":0,"revivesGiven":0}}""").getAsJsonObject();
		assertThat(RecapCard.render(z).getWidth()).isEqualTo(1200);
	}

	@Test
	void formats() {
		assertThat(RecapCard.clock(65_400)).isEqualTo("1:05.4");
		assertThat(RecapCard.clock(3_725_000)).isEqualTo("1:02:05");
		assertThat(RecapCard.pct(1, 3)).isEqualTo("33%");
		assertThat(RecapCard.pct(1, 0)).isEqualTo("–");
	}
}
