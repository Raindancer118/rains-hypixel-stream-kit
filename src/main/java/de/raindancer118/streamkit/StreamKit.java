package de.raindancer118.streamkit;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import de.raindancer118.streamkit.core.ClipDirector;
import de.raindancer118.streamkit.core.Config;
import de.raindancer118.streamkit.core.OverlayServer;
import de.raindancer118.streamkit.core.StateHub;
import de.raindancer118.streamkit.core.Text;
import de.raindancer118.streamkit.core.obs.ObsClient;
import de.raindancer118.streamkit.mc.BlockTextures;
import de.raindancer118.streamkit.mc.CasingRenderer;
import de.raindancer118.streamkit.mc.Commands;
import de.raindancer118.streamkit.mc.Guns;
import de.raindancer118.streamkit.mc.MapScanner;
import de.raindancer118.streamkit.mc.Sidebar;
import de.raindancer118.streamkit.mc.SignalRecorder;
import de.raindancer118.streamkit.mc.StatsScreen;
import de.raindancer118.streamkit.mc.StreamKitHud;
import de.raindancer118.streamkit.mc.Teammates;
import de.raindancer118.streamkit.zombies.Boards;
import de.raindancer118.streamkit.zombies.Casings;
import de.raindancer118.streamkit.zombies.Ports;
import de.raindancer118.streamkit.zombies.Pump;
import de.raindancer118.streamkit.zombies.Rockets;
import de.raindancer118.streamkit.zombies.GunSounds;
import de.raindancer118.streamkit.zombies.Recoil;
import de.raindancer118.streamkit.zombies.Reload;
import de.raindancer118.streamkit.zombies.ShotTracker;
import de.raindancer118.streamkit.zombies.WeaponModels;
import de.raindancer118.streamkit.zombies.ZombiesGate;
import de.raindancer118.streamkit.zombies.ZombiesModule;
import de.raindancer118.streamkit.zombies.map.MapLibrary;
import de.raindancer118.streamkit.zombies.map.Terrain;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.hypixel.data.type.ServerType;
import net.hypixel.modapi.HypixelModAPI;
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class StreamKit implements ClientModInitializer {
	public static final String MOD_ID = "rainsstreamkit";
	public static final Logger LOG = LoggerFactory.getLogger("Rain's Hypixel Stream Kit");
	public static final int ACCENT = 0xE5484D;

	private static StreamKit instance;

	private Path dataDir;
	private Path configFile;
	private volatile Config config;
	private final StateHub hub = new StateHub();
	private OverlayServer server;
	private String serverError;
	private ObsClient obs;
	private String obsKey;
	private ClipDirector clips;
	private ZombiesModule zombies;
	private ShotTracker shots;
	private MapLibrary maps;
	private final WeaponModels weaponModels = new WeaponModels();
	private final Reload reload = new Reload();
	private final Recoil recoil = new Recoil();
	private final Ports ports = Ports.load();
	private final Pump pump = new Pump();
	/** The own gun's ejection port in the hand's view space, as last drawn. */
	private final Vector3f portView = new Vector3f();
	private String portGun;
	private long portAt;
	private final Casings casings = new Casings();
	private final CasingRenderer casingRenderer = new CasingRenderer();
	private final Rockets rockets = new Rockets();
	private volatile boolean inZombies;
	private final MapScanner mapScanner = new MapScanner();
	private final BlockTextures blockTextures = new BlockTextures();
	private ExecutorService io;
	private long tick;
	private KeyMapping clipKey;
	private KeyMapping openKey;
	private JsonObject announcedGame;
	private Screen pendingScreen;
	private List<String> lastSidebar = List.of();
	private float lastHealth = -1;
	private boolean warnedServer;

	public static StreamKit get() {
		return instance;
	}

	@Override
	public void onInitializeClient() {
		instance = this;
		dataDir = FabricLoader.getInstance().getGameDir().resolve(MOD_ID);
		configFile = FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".json");
		config = Config.load(configFile);
		// lets the gametest run next to a client that already serves the overlays
		config.overlayPort = Integer.getInteger("rainsstreamkit.overlayPort", config.overlayPort);
		io = Executors.newSingleThreadExecutor(r -> {
			Thread t = new Thread(r, "streamkit-io");
			t.setDaemon(true);
			return t;
		});

		clips = new ClipDirector(this::saveClip, System::currentTimeMillis, config.clipCooldownSeconds * 1000L,
				clip -> Minecraft.getInstance().execute(() -> clipDone(clip)));
		clips.setEnabled(config.clipsEnabled);
		zombies = new ZombiesModule(dataDir, hub, clips, () -> config, io, System::currentTimeMillis);
		announcedGame = zombies.lastGame();
		shots = new ShotTracker(outcome -> zombies.shot(outcome));
		hub.put("session", zombies.session().json());
		maps = new MapLibrary(dataDir.resolve("maps"), hub, io, blockTextures);
		startServer();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		clipKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rainsstreamkit.clip", InputConstants.Type.KEYBOARD, InputConstants.KEY_F9, category));
		openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.rainsstreamkit.open", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category));

		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			// The action bar is taken from Hud.setOverlayMessage, which also sees the dedicated packet.
			if (!overlay) {
				String text = message.getString();
				zombies.chat(text);
				if (zombies.inGame()) {
					shots.gold(tick, ShotTracker.gold(Text.plain(text)));
				}
			}
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> mc.execute(this::announceServerProblem));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> mc.execute(() -> location(null, null, null, null)));
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> shutdown());
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> Commands.register(dispatcher, this));
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			casingRenderer.submit(context, casings);
			casingRenderer.submit(context, rockets);
		});
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), new StreamKitHud(this));

		HypixelModAPI api = HypixelModAPI.getInstance();
		api.subscribeToEventPacket(ClientboundLocationPacket.class);
		api.createHandler(ClientboundLocationPacket.class, packet -> Minecraft.getInstance().execute(() -> location(
				packet.getServerType().map(ServerType::name).orElse(null),
				packet.getMode().orElse(null),
				packet.getMap().orElse(null),
				packet.getServerName())));
		LOG.info("Overlays at {}", server == null ? "(not running: " + serverError + ")" : server.url("stats"));
	}

	/** Hypixel's location packet: where the player is now, all null once disconnected. */
	public void location(String serverType, String mode, String map, String server) {
		boolean wasIn = zombies.inGame();
		if (!onHypixel()) {
			// a non-Hypixel server speaking the location channel counts as being nowhere
			serverType = mode = map = server = null;
		}
		boolean zombiesGame = ZombiesGate.zombiesGame(serverType != null, serverType, mode);
		zombies.location(serverType, mode, map, server);
		inZombies = zombiesGame;
		weaponModels.active(inZombies && config.weaponModels);
		if (inZombies && map != null) {
			maps.enter(map);
		} else {
			maps.leave();
		}
		lastSidebar = List.of();
		lastHealth = -1;
		if (!wasIn && zombiesGame && config.obsEnabled && config.obsStartReplayBuffer) {
			obs().replayBufferActive()
					.thenCompose(active -> active ? CompletableFuture.completedFuture(null) : obs().startReplayBuffer())
					.exceptionally(e -> null);
		}
	}

	/** Hypixel by the address typed in or by the brand it reports, so a proxy or tunnel still counts. */
	private static boolean onHypixel() {
		if (Boolean.getBoolean("rainsstreamkit.assumeHypixel")) {
			return true;
		}
		Minecraft mc = Minecraft.getInstance();
		ServerData server = mc.getCurrentServer();
		ClientPacketListener connection = mc.getConnection();
		return ZombiesGate.hypixel(server == null ? null : server.ip, connection == null ? null : connection.serverBrand());
	}

	private void tick(Minecraft mc) {
		tick++;
		if (pendingScreen != null) {
			mc.gui.setScreen(pendingScreen);
			pendingScreen = null;
		}
		while (clipKey.consumeClick()) {
			clips.manual();
		}
		while (openKey.consumeClick()) {
			mc.gui.setScreen(new StatsScreen(this, mc.gui.screen()));
		}

		LocalPlayer player = mc.player;
		if (player != null && mc.level != null) {
			zombies.ownName(mc.getUser().getName());
			if (zombies.inGame()) {
				ItemStack held = player.getInventory().getSelectedItem();
				shots.tick(tick, new ShotTracker.Sample(
						held.isEmpty() ? -1 : player.getInventory().getSelectedSlot(),
						held.isEmpty() ? "" : Text.plain(held.getHoverName().getString()),
						player.experienceLevel));
			}
			SignalRecorder.tick(zombies, mc, player, tick);
			recoil.tick();
			if (inZombies) {
				for (Pump.Shell rack : pump.starting(mc.level.getGameTime())) {
					if (mc.level.getEntity(rack.shooter()) instanceof Player shooter) {
						rackSound(mc, shooter);
					}
				}
				for (Pump.Shell shell : pump.due(mc.level.getGameTime())) {
					if (mc.level.getEntity(shell.shooter()) instanceof Player shooter) {
						eject(mc, shooter, shell.gun());
					}
				}
				casings.tick(CasingRenderer.world(), this::tink);
				rockets.tick(CasingRenderer.solid());
			} else {
				casings.clear();
				rockets.clear();
				pump.clear();
			}
			if (weaponModels.active()) {
				ItemStack held = player.getInventory().getSelectedItem();
				reload.tick(player.getInventory().getSelectedSlot(), held.getDamageValue(), held.getMaxDamage());
			}
			if (player.getHealth() != lastHealth) {
				lastHealth = player.getHealth();
				zombies.health(player.getHealth(), player.getMaxHealth());
			}
			if (inZombies && tick % 5 == 0) {
				List<String> lines = Sidebar.read(mc.level);
				if (!lines.equals(lastSidebar)) {
					lastSidebar = lines;
					zombies.sidebarChanged(lines);
					zombies.sidebar(lines);
				}
			}
		}
		mapScanner.tick(mc, maps.current(), tick);
		if (player != null && maps.current() != null) {
			if (tick % 10 == 0) {
				maps.publish(player.getBlockY(), player.getX(), player.getZ(), player.getYRot(),
						config.mapTeammates ? Teammates.inSight(mc) : List.of());
			}
			if (tick % 1200 == 0) {
				maps.saveSoon();
			}
		}
		zombies.tick();
		clips.tick();
		announceFinishedGame();
	}

	/** One chat line per finished game: the result, hover for the recap, click for every stat. */
	private void announceFinishedGame() {
		JsonObject last = zombies.lastGame();
		if (last == announcedGame) {
			return;
		}
		announcedGame = last;
		if (last == null || !config.recapChat) {
			return;
		}
		MutableComponent hover = Component.empty();
		List<String> tip = Boards.tooltip(last);
		for (int n = 0; n < tip.size(); n++) {
			hover.append(Component.literal(tip.get(n) + (n < tip.size() - 1 ? "\n" : "")));
		}
		String result = Boards.bool(last, "won") ? "§6Won " : "§cRound " + last.get("round").getAsInt() + " §7on ";
		say(Component.literal(result + "§f" + Boards.str(last, "map", "Zombies") + " §8· ")
				.append(Component.literal("§bAll stats").withStyle(s -> s
						.withClickEvent(new ClickEvent.RunCommand("sk"))
						.withHoverEvent(new HoverEvent.ShowText(hover)))));
	}

	public void title(Component text) {
		zombies.title(text.getString());
	}

	public void subtitle(Component text) {
		zombies.subtitle(text.getString());
	}

	public void actionBar(Component text) {
		zombies.actionBar(text.getString());
	}

	private CompletableFuture<String> saveClip() {
		if (!config.obsEnabled) {
			return CompletableFuture.failedFuture(new IllegalStateException("OBS is off. Turn it on in /sk"));
		}
		return obs().saveReplayBuffer();
	}

	private void clipDone(ClipDirector.Clip clip) {
		JsonObject event = new JsonObject();
		event.addProperty("reason", clip.reason());
		JsonArray labels = new JsonArray();
		clip.labels().forEach(labels::add);
		event.add("labels", labels);
		if (clip.path() != null) {
			event.addProperty("path", clip.path());
		}
		if (clip.error() != null) {
			event.addProperty("error", clip.error());
			say(Component.literal("Clip failed: " + clip.error()).withStyle(ChatFormatting.GRAY));
		} else {
			zombies.clipSaved();
			say(Component.literal("Clip saved: " + String.join(" · ", clip.labels())).withStyle(ChatFormatting.GRAY));
		}
		hub.event("clip", event);
	}

	public synchronized ObsClient obs() {
		String key = config.obsHost + ":" + config.obsPort + ":" + config.obsPassword.hashCode();
		if (obs == null || !key.equals(obsKey)) {
			if (obs != null) {
				obs.close();
			}
			obs = new ObsClient(config.obsHost, config.obsPort, config.obsPassword);
			obsKey = key;
		}
		return obs;
	}

	private void startServer() {
		try {
			server = new OverlayServer(hub, dataDir, config.overlayPort);
			server.image("/api/map.png", q -> {
				try {
					int x = Integer.parseInt(q.get("x")), z = Integer.parseInt(q.get("z"));
					Terrain.Bounds region = new Terrain.Bounds(x, z, x + Integer.parseInt(q.get("w")) - 1, z + Integer.parseInt(q.get("h")) - 1);
					int px = Math.clamp(Integer.parseInt(q.getOrDefault("px", "8")), 1, BlockTextures.SIZE);
					return maps.png(q.getOrDefault("map", ""), Integer.parseInt(q.getOrDefault("floor", "0")),
							"1".equals(q.get("roofs")), region, px);
				} catch (NumberFormatException | NullPointerException e) {
					return null;
				}
			});
			serverError = null;
		} catch (IOException e) {
			server = null;
			serverError = "port " + config.overlayPort + " is taken";
			LOG.warn("Overlay server did not start: {}", e.toString());
		}
	}

	private void announceServerProblem() {
		if (server == null && !warnedServer) {
			warnedServer = true;
			say(Component.literal("Overlays are off: " + serverError + ". Pick another port in /sk.").withStyle(ChatFormatting.GRAY));
		}
	}

	public Config config() {
		return config;
	}

	/** Saves and applies new settings; restarts the overlay server only when its port changed. */
	public void apply(Config updated) {
		int oldPort = config.overlayPort;
		config = updated;
		clips.setCooldownMs(updated.clipCooldownSeconds * 1000L);
		clips.setEnabled(updated.clipsEnabled);
		weaponModels.active(inZombies && updated.weaponModels);
		if (server == null || oldPort != updated.overlayPort) {
			if (server != null) {
				server.close();
			}
			startServer();
			warnedServer = false;
		}
		try {
			updated.save(configFile);
		} catch (IOException e) {
			LOG.warn("Could not save settings: {}", e.toString());
		}
	}

	public String overlayUrl() {
		return server == null ? null : "http://127.0.0.1:" + server.port() + "/";
	}

	public String serverError() {
		return serverError;
	}

	public ClipDirector clips() {
		return clips;
	}

	public BlockTextures blockTextures() {
		return blockTextures;
	}

	public MapLibrary maps() {
		return maps;
	}

	public WeaponModels weaponModels() {
		return weaponModels;
	}

	public Recoil recoil() {
		return recoil;
	}

	/**
	 * Swaps Hypixel's one-for-all gun and reload sounds for the sound of the gun held by whoever made them, and
	 * kicks the own gun back on the own shots. True if the original sound is replaced.
	 */
	public boolean gunSound(ClientboundSoundPacket packet) {
		Minecraft mc = Minecraft.getInstance();
		if (!inZombies || mc.level == null || mc.player == null || !gunFeaturesOn()) {
			return false;
		}
		String sound = packet.getSound().unwrapKey().map(k -> k.identifier().toString())
				.orElseGet(() -> packet.getSound().value().location().toString());
		List<GunSounds.Shooter> shooters = new ArrayList<>();
		for (Player p : mc.level.players()) {
			String gun = Guns.gun(p.getMainHandItem());
			if (gun != null) {
				Vec3 eye = p.getEyePosition();
				shooters.add(new GunSounds.Shooter(gun, eye.x, eye.y, eye.z, p == mc.player, p.getId()));
			}
		}
		GunSounds.Play play = GunSounds.replace(sound, packet.getPitch(), packet.getX(), packet.getY(), packet.getZ(), shooters);
		if (play == null) {
			return false;
		}
		if (play.self() && play.shot() && weaponModels.active()) {
			recoil.fire(play.gun());
			if (Pump.pumped(play.gun())) {
				pump.fired(mc.level.getGameTime());
			}
		}
		if (play.shot() && Pump.pumped(play.gun())) {
			// the shell stays in the chamber until the pump is racked
			pump.racked(play.shooter(), play.gun(), mc.level.getGameTime(), GunSounds.ejects(play, config),
					GunSounds.swaps(play, config));
		} else if (GunSounds.ejects(play, config) && mc.level.getEntity(play.shooter()) instanceof Player shooter) {
			eject(mc, shooter, play.gun());
		}
		if (play.shot() && "rocket_launcher".equals(play.gun()) && mc.level.getEntity(play.shooter()) instanceof Player shooter) {
			rockets.fired(shooter.getId(), mc.level.getGameTime());
			if (weaponModels.active()) {
				launch(mc, shooter);
			}
		}
		if (!GunSounds.swaps(play, config)) {
			return false;
		}
		float volume = (play.self() ? 0.8f : 1f) * config.gunVolume / 100f;
		float pitch = 0.95f + mc.level.getRandom().nextFloat() * 0.1f;
		mc.getSoundManager().play(new SimpleSoundInstance(SoundEvent.createVariableRangeEvent(Identifier.parse(play.event())),
				SoundSource.PLAYERS, volume, pitch, mc.level.getRandom(), packet.getX(), packet.getY(), packet.getZ()));
		return true;
	}

	/** Throws a spent case out of the right of the gun, where its ejection port is. */
	private void eject(Minecraft mc, Player shooter, String gun) {
		Casings.Kind kind = Casings.kind(gun);
		if (kind == null) {
			return;
		}
		RandomSource random = mc.level.getRandom();
		double yaw = Math.toRadians(shooter.getYRot());
		double side = shooter.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw)).scale(side);
		Vec3 look = shooter.getViewVector(1f);
		boolean firstPerson = shooter == mc.player && mc.options.getCameraType().isFirstPerson();
		Vec3 up = right.cross(look).normalize().scale(side);
		// The gun in hand is drawn over the world, so in first person the case starts where the rear of the slide
		// sits on screen, just above it, and arcs up and out to the right over it.
		Vec3 drawn = firstPerson ? drawnPort(mc, gun) : null;
		Vec3 at = drawn != null ? drawn
				: firstPerson ? shooter.getEyePosition().add(look.scale(0.45)).add(right.scale(0.47)).add(up.scale(-0.1))
				: shooter.getEyePosition().add(look.scale(0.45)).add(right.scale(0.3)).add(0, -0.35, 0);
		// every case takes nearly the same arc, with only a little scatter
		Vec3 velocity = right.scale(0.11 + random.nextFloat() * 0.01).add(up.scale(0.16 + random.nextFloat() * 0.016))
				.add(look.scale(0.02)).add(carried(shooter));
		casings.eject(kind, at.x, at.y, at.z, velocity.x, velocity.y, velocity.z, shooter.getYRot(), random.nextLong(), config.casingScale);
	}

	/** The shooter's motion a case keeps; standing players report a constant downward pull, which it must not. */
	static Vec3 carried(Player shooter) {
		Vec3 motion = shooter.getDeltaMovement();
		return shooter.onGround() ? new Vec3(motion.x, 0, motion.z) : motion;
	}

	/**
	 * The world point that sits on screen where the gun in hand shows its ejection port, or null if the hand was not
	 * drawn with this gun just now.
	 */
	public Vec3 drawnPort(Minecraft mc, String gun) {
		if (!gun.equals(portGun) || System.nanoTime() - portAt > 250_000_000L) {
			return null;
		}
		Camera camera = mc.gameRenderer.mainCamera();
		float hudFov = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.hudFov;
		float[] p = Ports.toWorldFov(new float[] {portView.x, portView.y, portView.z}, hudFov, camera.getFov());
		// view space has x to the right, y up and the eyes looking down -z
		Vector3fc left = camera.leftVector(), up = camera.upVector(), forward = camera.forwardVector();
		return camera.position().add(
				-left.x() * p[0] + up.x() * p[1] - forward.x() * p[2],
				-left.y() * p[0] + up.y() * p[1] - forward.y() * p[2],
				-left.z() * p[0] + up.z() * p[1] - forward.z() * p[2]);
	}

	/** The rocket leaves the launcher's muzzle along the line of sight. */
	private void launch(Minecraft mc, Player shooter) {
		double yaw = Math.toRadians(shooter.getYRot());
		double side = shooter.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw)).scale(side);
		Vec3 look = shooter.getViewVector(1f);
		boolean firstPerson = shooter == mc.player && mc.options.getCameraType().isFirstPerson();
		Vec3 at = shooter.getEyePosition().add(look.scale(firstPerson ? 1.1 : 1.0)).add(right.scale(firstPerson ? 0.3 : 0.35))
				.add(0, firstPerson ? -0.2 : -0.3, 0);
		Vec3 velocity = look.scale(1.6);
		rockets.launch(at.x, at.y, at.z, velocity.x, velocity.y, velocity.z, shooter.getYRot(), shooter.getXRot());
	}

	private void tink(Casings.Kind kind, double x, double y, double z, float strength) {
		Minecraft mc = Minecraft.getInstance();
		if (!config.casingSounds) {
			return;
		}
		float pitch = kind.pitch * (0.92f + mc.level.getRandom().nextFloat() * 0.16f);
		mc.getSoundManager().play(new SimpleSoundInstance(
				SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(MOD_ID, "casing." + kind.sound)),
				SoundSource.PLAYERS, (0.25f + 0.35f * strength) * config.casingVolume / 100f, pitch, mc.level.getRandom(), x, y, z));
	}

	private void rackSound(Minecraft mc, Player shooter) {
		float volume = (shooter == mc.player ? 0.8f : 1f) * 0.7f * config.gunVolume / 100f;
		Vec3 at = shooter.getEyePosition();
		mc.getSoundManager().play(new SimpleSoundInstance(
				SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(MOD_ID, GunSounds.PUMP_EVENT)),
				SoundSource.PLAYERS, volume, 0.97f + mc.level.getRandom().nextFloat() * 0.06f, mc.level.getRandom(), at.x, at.y, at.z));
	}

	private boolean gunFeaturesOn() {
		return weaponModels.active() || config.casings || config.gunSounds || config.reloadSounds;
	}

	public Pump pump() {
		return pump;
	}

	public Ports ports() {
		return ports;
	}

	/** Called by the hand renderer each frame with where the held gun's port is drawn. */
	public void handPort(String gun, Vector3f view) {
		portView.set(view);
		portGun = gun;
		portAt = System.nanoTime();
	}

	public Rockets rockets() {
		return rockets;
	}

	public Casings casings() {
		return casings;
	}

	public Reload reload() {
		return reload;
	}

	public ZombiesModule zombies() {
		return zombies;
	}

	public void openLater(Screen screen) {
		pendingScreen = screen;
	}

	public static void say(Component message) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			MutableComponent prefix = Component.literal("RSK ").withColor(ACCENT);
			mc.player.sendSystemMessage(prefix.append(message));
		}
	}

	private void shutdown() {
		maps.leave();
		zombies.close();
		if (server != null) {
			server.close();
		}
		if (obs != null) {
			obs.close();
		}
		io.shutdown();
		try {
			// The io thread is a daemon: wait for the last map save before the JVM goes.
			io.awaitTermination(3, java.util.concurrent.TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
