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

	private static boolean has(BufferedImage image, int rgb) {
		for (int x = 0; x < image.getWidth(); x++) {
			for (int y = 0; y < image.getHeight(); y++) {
				if ((image.getRGB(x, y) >>> 24) == 0xFF && (image.getRGB(x, y) & 0xFFFFFF) == rgb) {
					return true;
				}
			}
		}
		return false;
	}

	@Test
	void rendersTheDemoGameAsATooltipForAHumanToLookAt() throws Exception {
		BufferedImage card = RecapCard.render(demo());
		assertThat(card.getWidth() % RecapCard.SCALE).isZero();
		assertThat(card.getHeight() % RecapCard.SCALE).isZero();
		// Transparent around the box, the violet border at the top, the rarity colour of the run.
		assertThat(card.getRGB(0, 0) >>> 24).isZero();
		assertThat(has(card, 0x5000FF)).isTrue();
		assertThat(has(card, 0xAA00AA)).isTrue();
		assertThat(has(card, 0xFFAA00)).as("gold figure").isTrue();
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
		assertThat(RecapCard.render(z).getWidth()).isPositive();
	}
}
