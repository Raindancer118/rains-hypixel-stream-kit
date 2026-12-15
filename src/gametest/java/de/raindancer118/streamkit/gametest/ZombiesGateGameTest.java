package de.raindancer118.streamkit.gametest;

import de.raindancer118.streamkit.StreamKit;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** A Zombies location from a server that is not Hypixel must not wake up anything of the Zombies part. */
public class ZombiesGateGameTest implements FabricClientGameTest {
	private static final String ASSUME = "rainsstreamkit.assumeHypixel";

	@Override
	public void runTest(ClientGameTestContext context) {
		StreamKit mod = StreamKit.get();
		String before = System.getProperty(ASSUME);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(20);
			context.runOnClient(client -> {
				System.setProperty(ASSUME, "false");
				mod.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End", "not-hypixel");
				if (mod.weaponModels().active()) {
					throw new AssertionError("Gun models switched on outside Hypixel");
				}
				if (mod.maps().current() != null) {
					throw new AssertionError("Strat map started outside Hypixel");
				}
				mod.location(null, null, null, null);

				System.setProperty(ASSUME, "true");
				mod.location("ARCADE", "LOBBY", null, "hypixel-lobby");
				if (mod.weaponModels().active()) {
					throw new AssertionError("Gun models switched on in an Arcade lobby");
				}
				mod.location("ARCADE", "ZOMBIES_DEAD_END", "Dead End", "hypixel-game");
				if (!mod.weaponModels().active()) {
					throw new AssertionError("Gun models stayed off in a Hypixel Zombies game");
				}
				mod.location(null, null, null, null);
			});
		} finally {
			if (before == null) {
				System.clearProperty(ASSUME);
			} else {
				System.setProperty(ASSUME, before);
			}
		}
	}
}
