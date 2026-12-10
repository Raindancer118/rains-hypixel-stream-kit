package de.raindancer118.streamkit.mc;

import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.core.Config;
import de.raindancer118.streamkit.core.obs.ObsClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.tabs.MenuTabBar;
import net.minecraft.client.gui.components.tabs.Tab;
import net.minecraft.client.gui.components.tabs.TabManager;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** The settings, in tabs. Changes apply when the screen closes. */
public final class SettingsScreen extends Screen {
	private enum Page {
		HUD("HUD"), GUNS("Guns"), OVERLAYS("Overlays"), OBS("OBS"), CLIPS("Clips");

		final String title;

		Page(String title) {
			this.title = title;
		}
	}

	/** The sidebar lines that can be switched off, in Boards.stats order. */
	static final String[][] LINES = {
			{"round", "Round"}, {"time", "Time"}, {"split", "Last round"}, {"accuracy", "Accuracy"},
			{"headshots", "Headshots"}, {"gold", "Gold"}, {"downs", "Downs"}, {"revives", "Revives"}, {"best", "Best"}};

	private static final int FOOTER = 33;
	private static final int[] COOLDOWNS = {10, 20, 30, 60, 120};
	private static final int[] VOLUMES = {25, 50, 75, 100, 125, 150, 200};
	private static final float[] CASING_SIZES = {1f, 1.5f, 2f, 3f};

	private final StreamKit mod;
	private final Screen parent;
	private final Config draft;
	private final TabManager tabManager = new TabManager(widget -> { }, widget -> { }, this::onTabSelected, tab -> { });

	private Page page = Page.HUD;
	private MenuTabBar tabBar;
	private int top;
	private String status = "";
	private final List<String[]> labels = new ArrayList<>();

	public SettingsScreen(StreamKit mod, Screen parent) {
		super(Component.literal("Stream Kit settings"));
		this.mod = mod;
		this.parent = parent;
		this.draft = mod.config().copy();
	}

	/** Opens on the n-th tab (HUD, Guns, Overlays, OBS, Clips). */
	public SettingsScreen showPage(int index) {
		page = Page.values()[index];
		return this;
	}

	@Override
	protected void init() {
		labels.clear();
		List<Tab> tabs = new ArrayList<>();
		for (Page each : Page.values()) {
			tabs.add(new PageTab(each));
		}
		tabBar = MenuTabBar.builder(tabManager, width).addTabs(tabs.toArray(Tab[]::new)).build();
		addRenderableWidget(tabBar);
		tabBar.arrangeElements(width);
		top = tabBar.getRectangle().bottom() + 10;
		tabManager.setTabArea(new ScreenRectangle(0, top, width, height - FOOTER - top));
		tabBar.selectTab(page.ordinal(), false);

		switch (page) {
			case HUD -> initHud();
			case GUNS -> initGuns();
			case OVERLAYS -> initOverlays();
			case OBS -> initObs();
			case CLIPS -> initClips();
		}

		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
				.bounds(width / 2 - 100, height - FOOTER + 7, 200, 20).build());
	}

	private int left() {
		return width / 2 - 155;
	}

	private int right() {
		return width / 2 + 5;
	}

	private int row(int n) {
		return top + n * 24;
	}

	private CycleButton<Boolean> toggle(int x, int y, String label, boolean value, Consumer<Boolean> set) {
		return addRenderableWidget(CycleButton.onOffBuilder(value).create(x, y, 150, 20, Component.literal(label), (b, v) -> set.accept(v)));
	}

	private void initHud() {
		toggle(left(), row(0), "In-game sidebar", draft.hud, v -> draft.hud = v);
		addRenderableWidget(CycleButton.builder((Config.HudCorner c) -> Component.literal(corner(c)), draft.hudCorner)
				.withValues(Config.HudCorner.values())
				.create(right(), row(0), 150, 20, Component.literal("Corner"), (b, v) -> draft.hudCorner = v));
		toggle(left(), row(1), "Recap in chat", draft.recapChat, v -> draft.recapChat = v);
		toggle(right(), row(1), "Teammates on map", draft.mapTeammates, v -> draft.mapTeammates = v);
		labels.add(new String[]{"§7Lines on the sidebar and the stats overlay (grey is hidden)", String.valueOf(left()), String.valueOf(row(2) + 8)});
		// Three columns of names: white is shown, dark grey is left out.
		for (int n = 0; n < LINES.length; n++) {
			String key = LINES[n][0];
			Component name = Component.literal(LINES[n][1]);
			int x = left() + (n % 3) * 105;
			int y = row(3 + n / 3);
			addRenderableWidget(CycleButton.booleanBuilder(name.copy().withStyle(net.minecraft.ChatFormatting.WHITE),
							name.copy().withStyle(net.minecraft.ChatFormatting.DARK_GRAY), !draft.hiddenLines.contains(key))
					.displayOnlyValue()
					.create(x, y, 100, 20, name, (b, shown) -> {
						if (shown) {
							draft.hiddenLines.remove(key);
						} else {
							draft.hiddenLines.add(key);
						}
					}));
		}
	}

	private void initGuns() {
		toggle(left(), row(0), "3D guns", draft.weaponModels, v -> draft.weaponModels = v);
		toggle(right(), row(0), "Recoil", draft.recoil, v -> draft.recoil = v);
		toggle(left(), row(1), "Reload tilt", draft.reloadTilt, v -> draft.reloadTilt = v);
		toggle(right(), row(1), "Casings", draft.casings, v -> draft.casings = v);
		toggle(left(), row(2), "Teammates' casings", draft.teammateCasings, v -> draft.teammateCasings = v);
		List<Float> sizes = new ArrayList<>();
		for (float size : CASING_SIZES) {
			sizes.add(size);
		}
		if (!sizes.contains(draft.casingScale)) {
			sizes.add(draft.casingScale);
		}
		addRenderableWidget(CycleButton.builder((Float f) -> Component.literal(String.format(Locale.ROOT, "%sx",
						f == Math.floor(f) ? String.valueOf(f.intValue()) : String.valueOf(f))), draft.casingScale)
				.withValues(sizes)
				.create(right(), row(2), 150, 20, Component.literal("Casing size"), (b, v) -> draft.casingScale = v));
		toggle(left(), row(3), "Shot sounds", draft.gunSounds, v -> draft.gunSounds = v);
		toggle(right(), row(3), "Reload sounds", draft.reloadSounds, v -> draft.reloadSounds = v);
		toggle(left(), row(4), "Casing clinks", draft.casingSounds, v -> draft.casingSounds = v);
		toggle(right(), row(4), "Teammates' sounds", draft.teammateGunSounds, v -> draft.teammateGunSounds = v);
		volume(left(), row(5), "Gun volume", draft.gunVolume, v -> draft.gunVolume = v);
		volume(right(), row(5), "Casing volume", draft.casingVolume, v -> draft.casingVolume = v);
		if (status.isEmpty()) {
			status = "§7Sounds that are off stay Hypixel's own";
		}
	}

	private void volume(int x, int y, String label, int value, Consumer<Integer> set) {
		List<Integer> volumes = new ArrayList<>();
		for (int volume : VOLUMES) {
			volumes.add(volume);
		}
		if (!volumes.contains(value)) {
			volumes.add(value);
		}
		addRenderableWidget(CycleButton.builder((Integer v) -> Component.literal(v + " %"), value)
				.withValues(volumes)
				.create(x, y, 150, 20, Component.literal(label), (b, v) -> set.accept(v)));
	}

	private void initOverlays() {
		labels.add(new String[]{"§7Overlay port", String.valueOf(left()), String.valueOf(row(0) + 6)});
		EditBox port = addRenderableWidget(new EditBox(font, right(), row(0), 150, 20, Component.literal("Overlay port")));
		port.setMaxLength(5);
		port.setValue(String.valueOf(draft.overlayPort));
		port.setResponder(v -> draft.overlayPort = parsePort(v, draft.overlayPort));
		Button open = addRenderableWidget(Button.builder(Component.literal("Open overlay page"), b -> {
			String url = mod.overlayUrl();
			if (url != null) {
				ConfirmLinkScreen.confirmLinkNow(this, URI.create(url));
			}
		}).bounds(left(), row(1), 310, 20).build());
		open.active = mod.overlayUrl() != null;
		toggle(left(), row(2), "Recap PNG", draft.recapPng, v -> draft.recapPng = v);
		toggle(right(), row(2), "Record signals", draft.recordSignals, v -> draft.recordSignals = v);
		status = mod.overlayUrl() != null ? "§7Running at §f" + mod.overlayUrl() : "§cNot running: " + mod.serverError();
	}

	private void initObs() {
		toggle(left(), row(0), "OBS connection", draft.obsEnabled, v -> draft.obsEnabled = v);
		toggle(right(), row(0), "Start replay buffer", draft.obsStartReplayBuffer, v -> draft.obsStartReplayBuffer = v);
		labels.add(new String[]{"§7Host and port", String.valueOf(left()), String.valueOf(row(1) + 6)});
		EditBox host = addRenderableWidget(new EditBox(font, right(), row(1), 100, 20, Component.literal("OBS host")));
		host.setMaxLength(253);
		host.setValue(draft.obsHost);
		host.setResponder(v -> draft.obsHost = v.isBlank() ? "127.0.0.1" : v.trim());
		EditBox port = addRenderableWidget(new EditBox(font, right() + 104, row(1), 46, 20, Component.literal("OBS port")));
		port.setMaxLength(5);
		port.setValue(String.valueOf(draft.obsPort));
		port.setResponder(v -> draft.obsPort = parsePort(v, draft.obsPort));
		labels.add(new String[]{"§7WebSocket password", String.valueOf(left()), String.valueOf(row(2) + 6)});
		EditBox password = addRenderableWidget(new EditBox(font, right(), row(2), 150, 20, Component.literal("OBS password")));
		password.setMaxLength(256);
		password.setValue(draft.obsPassword);
		// Shown as dots: the password can be on stream while this screen is open.
		password.addFormatter((text, offset) -> FormattedCharSequence.forward("•".repeat(text.length()), Style.EMPTY));
		password.setResponder(v -> draft.obsPassword = v);
		addRenderableWidget(Button.builder(Component.literal("Test connection"), b -> testObs()).bounds(left(), row(3), 310, 20).build());
		if (status.isEmpty()) {
			status = "§7In OBS: Tools, WebSocket Server Settings";
		}
	}

	private void initClips() {
		toggle(left(), row(0), "Auto-clips", draft.clipsEnabled, v -> draft.clipsEnabled = v);
		List<Integer> cooldowns = new ArrayList<>();
		for (int c : COOLDOWNS) {
			cooldowns.add(c);
		}
		if (!cooldowns.contains(draft.clipCooldownSeconds)) {
			cooldowns.add(draft.clipCooldownSeconds);
		}
		addRenderableWidget(CycleButton.builder((Integer s) -> Component.literal(s + " s"), draft.clipCooldownSeconds)
				.withValues(cooldowns)
				.create(right(), row(0), 150, 20, Component.literal("Gap between clips"), (b, v) -> draft.clipCooldownSeconds = v));
		toggle(left(), row(1), "Clutch revives", draft.clipRevive, v -> draft.clipRevive = v);
		toggle(right(), row(1), "Close calls", draft.clipCloseCall, v -> draft.clipCloseCall = v);
		toggle(left(), row(2), "New best", draft.clipNewBest, v -> draft.clipNewBest = v);
		toggle(right(), row(2), "Wins", draft.clipWin, v -> draft.clipWin = v);
		addRenderableWidget(Button.builder(Component.literal("Save a clip now"), b -> {
			mod.apply(draft.copy());
			mod.clips().manual();
			status = "§7Asked OBS for a clip";
		}).bounds(left(), row(3), 310, 20).build());
		if (status.isEmpty()) {
			status = "§7Clips come from OBS's replay buffer";
		}
	}

	private void testObs() {
		status = "§7Connecting to " + draft.obsHost + ":" + draft.obsPort + " …";
		ObsClient client = new ObsClient(draft.obsHost, draft.obsPort, draft.obsPassword);
		client.replayBufferActive().whenComplete((active, error) -> {
			client.close();
			String text = error != null
					? "§c" + rootMessage(error)
					: active ? "§aConnected · replay buffer is running" : "§eConnected · replay buffer is off";
			minecraft.execute(() -> status = text);
		});
	}

	private static String rootMessage(Throwable error) {
		Throwable cause = error;
		while (cause.getCause() != null) {
			cause = cause.getCause();
		}
		return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
	}

	private static int parsePort(String value, int fallback) {
		try {
			int port = Integer.parseInt(value.trim());
			return port >= 1 && port <= 65535 ? port : fallback;
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	private static String corner(Config.HudCorner corner) {
		String[] words = corner.name().toLowerCase(Locale.ROOT).split("_");
		return Character.toUpperCase(words[0].charAt(0)) + words[0].substring(1) + " " + words[1];
	}

	private void onTabSelected(Tab tab) {
		if (tab instanceof PageTab(Page selected) && selected != page) {
			page = selected;
			status = "";
			rebuildWidgets();
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(g, mouseX, mouseY, partialTick);
		g.blit(RenderPipelines.GUI_TEXTURED, Screen.INWORLD_FOOTER_SEPARATOR, 0, height - FOOTER - 2, 0.0f, 0.0f, width, 2, 32, 2);
		for (String[] label : labels) {
			g.text(font, label[0], Integer.parseInt(label[1]), Integer.parseInt(label[2]), 0xFFFFFFFF, true);
		}
		if (!status.isEmpty()) {
			g.text(font, status, width / 2 - font.width(status) / 2, height - FOOTER - 16, 0xFFFFFFFF, true);
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (tabBar != null && tabBar.keyPressed(event)) {
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		mod.apply(draft);
		minecraft.gui.setScreen(parent);
	}

	private record PageTab(Page page) implements Tab {
		private static final Layout EMPTY = LinearLayout.vertical();

		@Override
		public Component getTabTitle() {
			return Component.literal(page.title);
		}

		@Override
		public Component getTabExtraNarration() {
			return CommonComponents.EMPTY;
		}

		@Override
		public void visitChildren(Consumer<AbstractWidget> consumer) {
		}

		@Override
		public void doLayout(ScreenRectangle area) {
		}

		@Override
		public Layout getLayout() {
			return EMPTY;
		}
	}
}
