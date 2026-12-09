package de.raindancer118.streamkit.mc;

import com.google.gson.JsonObject;
import de.raindancer118.streamkit.StreamKit;
import de.raindancer118.streamkit.zombies.Boards;
import de.raindancer118.streamkit.zombies.Details;
import de.raindancer118.streamkit.zombies.PersonalBests;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.tabs.MenuTabBar;
import net.minecraft.client.gui.components.tabs.Tab;
import net.minecraft.client.gui.components.tabs.TabManager;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * All the stats in one place, laid out like the mod's other menus: the game (live or finished) as its
 * tooltip next to every detail, past games, bests per map and tonight's totals, under vanilla's tab bar.
 */
public final class StatsScreen extends Screen {
	public enum Page {
		GAME("Game"), MAP("Map"), HISTORY("History"), BESTS("Bests"), TONIGHT("Tonight");

		final String title;

		Page(String title) {
			this.title = title;
		}
	}

	private static final int FOOTER = 33;
	private static final int ROW = 12;
	private static final int MAX_CONTENT = 520;
	private static final int HISTORY_LIMIT = 200;

	private final StreamKit mod;
	private final Screen parent;
	private final TabManager tabManager = new TabManager(widget -> { }, widget -> { }, this::onTabSelected, tab -> { });

	private Page page = Page.GAME;
	private MenuTabBar tabBar;
	private int contentTop;
	private int contentBottom;
	private int scroll;
	private int contentHeight;

	/** A game picked from the history; null follows the running game, else the last one. */
	private JsonObject picked;
	private List<JsonObject> history = List.of();
	private final List<int[]> historyRows = new ArrayList<>();
	private MapView mapView;

	public StatsScreen(StreamKit mod, Screen parent) {
		super(Component.literal("Rain's Hypixel Stream Kit"));
		this.mod = mod;
		this.parent = parent;
	}

	public StatsScreen show(Page page) {
		this.page = page;
		return this;
	}

	/** Opens the map tab with roofs on, as seen from the sky. */
	public StatsScreen withRoofs() {
		if (mapView == null) {
			mapView = new MapView(mod, mod.blockTextures());
		}
		if (!mapView.roofs()) {
			mapView.toggleRoofs();
		}
		return this;
	}

	/** Opens the map tab on the next storey up from the one you stand on. */
	public StatsScreen withNextFloor() {
		if (mapView == null) {
			mapView = new MapView(mod, mod.blockTextures());
		}
		if (mapView.map() != null) {
			mapView.nextFloor(mapView.map());
		}
		return this;
	}

	public Page page() {
		return page;
	}

	@Override
	protected void init() {
		List<Tab> tabs = new ArrayList<>();
		for (Page each : Page.values()) {
			tabs.add(new PageTab(each));
		}
		tabBar = MenuTabBar.builder(tabManager, width).addTabs(tabs.toArray(Tab[]::new)).build();
		addRenderableWidget(tabBar);
		tabBar.arrangeElements(width);
		contentTop = tabBar.getRectangle().bottom() + 8;
		contentBottom = height - FOOTER - 4;
		tabManager.setTabArea(new ScreenRectangle(0, contentTop, width, contentBottom - contentTop));
		tabBar.selectTab(page.ordinal(), false);

		if (page == Page.HISTORY || page == Page.GAME) {
			history = mod.zombies().history(HISTORY_LIMIT);
		}
		if (page == Page.GAME && picked != null) {
			addRenderableWidget(Button.builder(Component.literal("Latest game"), b -> {
						picked = null;
						scroll = 0;
						rebuildWidgets();
					})
					.bounds(contentLeft() + contentWidth() - 90, contentTop - 5, 90, 16).build());
		}
		if (page == Page.MAP) {
			if (mapView == null) {
				mapView = new MapView(mod, mod.blockTextures());
			}
			var map = mapView.map();
			int right = contentLeft() + contentWidth();
			if (map != null) {
				Button floorButton = Button.builder(Component.literal(mapView.floorLabel(map)), b -> {
							mapView.nextFloor(map);
							b.setMessage(Component.literal(mapView.floorLabel(map)));
						})
						.bounds(right - 90, contentTop - 5, 90, 16).build();
				floorButton.active = map.floors().levels().size() > 1 && !mapView.roofs();
				addRenderableWidget(floorButton);
				addRenderableWidget(Button.builder(Component.literal(mapView.roofs() ? "Roofs: on" : "Roofs: off"), b -> {
							mapView.toggleRoofs();
							rebuildWidgets();
						})
						.bounds(right - 184, contentTop - 5, 90, 16).build());
				if (mapView.hasManyMaps()) {
					addRenderableWidget(Button.builder(Component.literal("Next map"), b -> {
								mapView.nextMap();
								rebuildWidgets();
							})
							.bounds(right - 278, contentTop - 5, 90, 16).build());
				}
			}
		}
		if (page == Page.TONIGHT) {
			addRenderableWidget(Button.builder(Component.literal("Start over"), b -> {
						mod.zombies().resetSession();
						rebuildWidgets();
					})
					.bounds(contentLeft() + contentWidth() - 90, contentTop, 90, 20).build());
		}

		int footerY = height - FOOTER + 7;
		addRenderableWidget(Button.builder(Component.literal("Settings"), b -> minecraft.gui.setScreen(new SettingsScreen(mod, this)))
				.bounds(width / 2 - 154, footerY, 100, 20).build());
		Button overlays = Button.builder(Component.literal("Overlays"), b -> {
					String url = mod.overlayUrl();
					if (url != null) {
						ConfirmLinkScreen.confirmLinkNow(this, URI.create(url));
					}
				})
				.bounds(width / 2 - 50, footerY, 100, 20).build();
		overlays.active = mod.overlayUrl() != null;
		addRenderableWidget(overlays);
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
				.bounds(width / 2 + 54, footerY, 100, 20).build());
	}

	private void onTabSelected(Tab tab) {
		if (tab instanceof PageTab(Page selected) && selected != page) {
			page = selected;
			scroll = 0;
			rebuildWidgets();
		}
	}

	private int contentWidth() {
		return Math.min(width - 24, MAX_CONTENT);
	}

	private int contentLeft() {
		return (width - contentWidth()) / 2;
	}

	/** What the game tab shows: a picked game, else the running one, else the last finished one. */
	public JsonObject shownGame() {
		if (picked != null) {
			return picked;
		}
		JsonObject live = mod.zombies().live();
		return live != null ? live : mod.zombies().lastGame();
	}

	// --- pages ----------------------------------------------------------------------------------

	private void drawGame(GuiGraphicsExtractor g) {
		JsonObject z = shownGame();
		if (z == null) {
			empty(g, "No game yet", "Play a round of Zombies and it shows up here.");
			return;
		}
		long now = System.currentTimeMillis();
		boolean live = picked == null && mod.zombies().live() != null;
		String when = live ? "§aLive" : "§8" + date(z);
		text(g, "§f" + Boards.str(z, "map", "Zombies") + " §7" + Boards.str(z, "difficulty", "") + "  " + when, contentLeft(), contentTop);

		List<String> tip = live ? liveTooltip(z, now) : Boards.tooltip(z);
		int tipW = Draw.tooltipWidth(tip);
		boolean side = contentWidth() - tipW >= 200;
		int top = contentTop + 14;
		int left = contentLeft();

		g.enableScissor(0, top, width, contentBottom);
		int y = top - scroll;
		int sectionsX = left;
		int sectionsW = contentWidth();
		if (side) {
			Draw.tooltip(g, tip, left, top);
			sectionsX = left + tipW + 12;
			sectionsW = contentWidth() - tipW - 12;
		} else {
			Draw.tooltip(g, tip, left, y);
			y += Draw.tooltipHeight(tip) + 10;
		}
		for (Boards.Board section : Details.of(z)) {
			y = section(g, section, z, now, sectionsX, y, sectionsW);
		}
		contentHeight = y + scroll - top;
		g.disableScissor();
	}

	/** While playing, the tooltip names the round reached so far instead of a rarity it does not have yet. */
	private static List<String> liveTooltip(JsonObject z, long now) {
		List<String> lines = new ArrayList<>(Boards.tooltip(z));
		lines.set(1, "§8" + Boards.str(z, "difficulty", "") + " · Round " + z.get("round").getAsInt() + " · " + Boards.fill(Boards.GAME_CLOCK, z, now));
		lines.removeLast();
		lines.add("§7§oStill running");
		return lines;
	}

	private int section(GuiGraphicsExtractor g, Boards.Board section, JsonObject z, long now, int x, int y, int w) {
		Font font = Draw.font();
		text(g, section.title(), x, y);
		g.fill(x, y + 10, x + w, y + 11, 0x33FFFFFF);
		y += 14;
		for (Boards.Line line : section.lines()) {
			text(g, line.left(), x, y);
			String right = Boards.fill(line.right(), z, now);
			text(g, right, x + w - font.width(right), y);
			y += ROW;
		}
		return y + 8;
	}

	private void drawHistory(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		historyRows.clear();
		if (history.isEmpty()) {
			empty(g, "No games yet", "Finished games are kept in rainsstreamkit/games.jsonl.");
			return;
		}
		Font font = Draw.font();
		int left = contentLeft();
		int right = left + contentWidth();
		g.enableScissor(0, contentTop, width, contentBottom);
		int y = contentTop - scroll;
		for (int n = 0; n < history.size(); n++) {
			JsonObject z = history.get(n);
			boolean hover = mouseY >= Math.max(y, contentTop) && mouseY < Math.min(y + 16, contentBottom) && mouseX >= left && mouseX < right;
			if (hover) {
				g.fill(left - 4, y, right + 4, y + 16, 0x24FFFFFF);
			}
			String result = Boards.bool(z, "won") ? "§6Won" : "§cR" + z.get("round").getAsInt();
			JsonObject acc = Boards.obj(z, "accuracy");
			String figures = result + " §8" + Boards.clockShort(Boards.i64(z, "elapsedMs")) + " §f" + Boards.pct(Boards.i(acc, "hits"), Boards.i(acc, "shots"));
			text(g, "§8" + date(z) + "  §f" + Boards.str(z, "map", "?") + " §7" + Boards.str(z, "difficulty", ""), left, y + 4);
			text(g, figures, right - font.width(figures), y + 4);
			historyRows.add(new int[]{y, n});
			y += 16;
		}
		contentHeight = history.size() * 16;
		g.disableScissor();
	}

	private void drawBests(GuiGraphicsExtractor g) {
		Map<String, PersonalBests.Run> bests = mod.zombies().bests();
		if (bests.isEmpty()) {
			empty(g, "No bests yet", "Your furthest round per map and difficulty lands here.");
			return;
		}
		Font font = Draw.font();
		int left = contentLeft();
		int right = left + contentWidth();
		g.enableScissor(0, contentTop, width, contentBottom);
		int y = contentTop - scroll;
		for (Map.Entry<String, PersonalBests.Run> e : bests.entrySet()) {
			String[] parts = e.getKey().split(" \\| ", 2);
			PersonalBests.Run run = e.getValue();
			text(g, "§f" + parts[0] + " §7" + (parts.length > 1 ? parts[1] : ""), left, y + 4);
			String figures = (run.won() ? "§6Won" : "§cR" + run.bestRound()) + " §8" + Boards.clockShort(run.durationMs());
			text(g, figures, right - font.width(figures), y + 4);
			g.fill(left, y + 15, right, y + 16, 0x1AFFFFFF);
			y += 16;
		}
		contentHeight = bests.size() * 16;
		g.disableScissor();
	}

	private void drawMap(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		text(g, "§f" + mapView.mapLabel() + (mod.maps().current() != null && mod.maps().current().name().equals(mapView.mapLabel()) ? "  §aLive" : ""),
				contentLeft(), contentTop);
		if (!mapView.draw(g, contentLeft(), contentTop + 14, contentWidth(), contentBottom - contentTop - 14, mouseX, mouseY)) {
			empty(g, "No map yet", "Play Zombies and the map fills in as you walk around.");
		}
	}

	private void drawTonight(GuiGraphicsExtractor g) {
		JsonObject s = mod.zombies().session().json();
		Boards.Board board = Boards.session(s);
		int y = contentTop + 28;
		section(g, new Boards.Board("§eTonight", board.lines().stream().filter(l -> !l.key().equals("gap")).toList()),
				s, System.currentTimeMillis(), contentLeft(), y, Math.min(contentWidth(), 260));
	}

	private void empty(GuiGraphicsExtractor g, String line, String hint) {
		int middle = (contentTop + contentBottom) / 2;
		Font font = Draw.font();
		g.text(font, line, width / 2 - font.width(line) / 2, middle - 10, 0xFFFFFFFF, true);
		g.text(font, hint, width / 2 - font.width(hint) / 2, middle + 2, 0xFFA0A0A0, true);
	}

	private static void text(GuiGraphicsExtractor g, String text, int x, int y) {
		g.text(Draw.font(), text, x, y, 0xFFFFFFFF, true);
	}

	private static String date(JsonObject z) {
		String date = Boards.str(z, "date", "");
		// 2026-12-09T14:02:11 → 12-09 14:02
		return date.length() >= 16 ? date.substring(5, 10) + " " + date.substring(11, 16) : date;
	}

	// --- frame ----------------------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(g, mouseX, mouseY, partialTick);
		g.blit(RenderPipelines.GUI_TEXTURED, Screen.INWORLD_FOOTER_SEPARATOR, 0, height - FOOTER - 2, 0.0f, 0.0f, width, 2, 32, 2);
		contentHeight = 0;
		switch (page) {
			case GAME -> drawGame(g);
			case HISTORY -> drawHistory(g, mouseX, mouseY);
			case BESTS -> drawBests(g);
			case TONIGHT -> drawTonight(g);
			case MAP -> drawMap(g, mouseX, mouseY);
		}
		scroll = Math.clamp(scroll, 0, Math.max(0, contentHeight - (contentBottom - contentTop) + 20));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (page == Page.HISTORY && event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && event.y() >= contentTop && event.y() < contentBottom) {
			for (int[] row : historyRows) {
				if (event.y() >= row[0] && event.y() < row[0] + 16) {
					picked = history.get(row[1]);
					page = Page.GAME;
					scroll = 0;
					rebuildWidgets();
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
		if (page == Page.MAP && deltaY != 0) {
			mapView.zoom(deltaY, mouseX, mouseY);
			return true;
		}
		if (deltaY != 0) {
			scroll -= (int) Math.round(deltaY * 20);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (page == Page.MAP && mapView != null) {
			mapView.pan(dx, dy);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public void removed() {
		if (mapView != null) {
			mapView.close();
		}
		super.removed();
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
