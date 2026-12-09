package de.raindancer118.streamkit.mc;

import com.mojang.brigadier.CommandDispatcher;
import de.raindancer118.streamkit.StreamKit;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/**
 * {@code /sk} opens the stats; the rest are shortcuts for things wanted mid-stream:
 * clip, hud, url, recap, reset, settings. {@code /rsk} is the same command, for when another mod owns /sk.
 */
public final class Commands {
	private Commands() {
	}

	public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher, StreamKit mod) {
		var root = dispatcher.register(literal("sk")
				.executes(c -> {
					mod.openLater(new StatsScreen(mod, null));
					return 1;
				})
				.then(literal("settings").executes(c -> {
					mod.openLater(new SettingsScreen(mod, null));
					return 1;
				}))
				.then(literal("clip").executes(c -> {
					mod.clips().manual();
					StreamKit.say(Component.literal("Asked OBS for a clip").withStyle(ChatFormatting.GRAY));
					return 1;
				}))
				.then(literal("hud").executes(c -> {
					var config = mod.config().copy();
					config.hud = !config.hud;
					mod.apply(config);
					StreamKit.say(Component.literal("Sidebar " + (config.hud ? "on" : "off")).withStyle(ChatFormatting.GRAY));
					return 1;
				}))
				.then(literal("url").executes(c -> {
					String url = mod.overlayUrl();
					if (url == null) {
						StreamKit.say(Component.literal("Overlays are off: " + mod.serverError()).withStyle(ChatFormatting.GRAY));
					} else {
						StreamKit.say(Component.literal(url).withStyle(s -> s.withUnderlined(true)
								.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent.OpenUrl(URI.create(url)))));
					}
					return 1;
				}))
				.then(literal("recap").executes(c -> {
					Path png = mod.zombies().latestRecap();
					if (Files.exists(png)) {
						StreamKit.say(Component.literal("Latest recap").withStyle(s -> s.withUnderlined(true)
								.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent.OpenFile(png))));
					} else {
						StreamKit.say(Component.literal("No recap yet").withStyle(ChatFormatting.GRAY));
					}
					return 1;
				}))
				.then(literal("reset").executes(c -> {
					mod.zombies().resetSession();
					StreamKit.say(Component.literal("Tonight's totals start over").withStyle(ChatFormatting.GRAY));
					return 1;
				})));
		dispatcher.register(literal("rsk").executes(root.getCommand()).redirect(root));
	}
}
