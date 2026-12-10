/*
 * Portiert aus SkyHanni (features.slayer.SlayerProfitTracker, utils.tracker.SkyHanniTracker,
 * utils.tracker.SkyHanniItemTracker, utils.tracker.ItemTrackerData, utils.tracker.TrackerData),
 * https://github.com/hannibal2/SkyHanni
 * Original code: SkyHanni (https://github.com/SkyHanniStudios/SkyHanni), (c) the SkyHanni contributors, LGPL-2.1.
 * Translated from Kotlin to Java and modified for Hypixel Slayer (2026). This file is licensed under LGPL-2.1.
 */
package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.AlertHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.Sidebar;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Slayer-Profit-Tracker wie bei SkyHanni: ein Tracker pro Slayer-Kategorie ("Revenant Horror V"),
 * jeweils mit Gesamt-Daten (gespeichert) und Sitzungs-Daten (seit Spielstart).
 */
public final class SlayerProfitTracker {
	private SlayerProfitTracker() {}

	/** SkyHanni: Tracker pausiert, wenn er so lange nicht verändert wurde. */

	private static final Pattern AUTO_SLAYER_BANK = Pattern.compile("Took (?<coins>.+) coins from your bank for auto-slayer\\.\\.\\.");

	// ------------------------------------------------------------------ Daten (ItemTrackerData)

	public static final class TrackedItem {
		public long timesGained = 0;
		public long totalAmount = 0;
		public boolean hidden = false;
		public transient long lastTimeUpdated = 0;
	}

	public static final class Data {
		public Map<String, TrackedItem> items = new HashMap<>();
		/** Negativ: was die Quest-Starts gekostet haben. */
		public long slayerSpawnCost = 0;
		public long slayerCompletedCount = 0;
		/** Verbrauchte Items (Shuriken, Gummy Polar Bear): Anzahl, wird wie die Spawn-Kosten vom Profit abgezogen. */
		public Map<String, Long> usedItems = new HashMap<>();
		public long uptimeMillis = 0;
		private transient Stopwatch stopwatch;

		public Stopwatch stopwatch() {
			if (stopwatch == null) stopwatch = new Stopwatch(uptimeMillis);
			return stopwatch;
		}

		public long getTotalUptime() {
			return stopwatch().getDuration();
		}

		void addItem(String id, int amount, boolean command) {
			TrackedItem item = items.computeIfAbsent(id, k -> new TrackedItem());
			if (!command) item.timesGained++;
			item.totalAmount += amount;
			item.lastTimeUpdated = System.currentTimeMillis();
			if (command && item.totalAmount <= 0) items.remove(id);
		}

		void reset() {
			items.clear();
			usedItems.clear();
			slayerSpawnCost = 0;
			slayerCompletedCount = 0;
			uptimeMillis = 0;
			stopwatch().reset();
		}

		void prepareSave() {
			uptimeMillis = stopwatch().getDuration();
		}
	}

	public enum DisplayMode {
		TOTAL("Gesamt", "Total"), SESSION("Session", "Session");

		private final String de, en;

		DisplayMode(String de, String en) {
			this.de = de;
			this.en = en;
		}

		public String displayName() {
			return Lang.t(de, en);
		}
	}

	/**
	 * Eine abgeschlossene Session für die Profit-Historie (eigene Erweiterung). Eine Session endet, wenn sie
	 * manuell zurückgesetzt wird oder der Spieler den Server verlässt; erst dann wird sie hier gespeichert.
	 */
	public static final class HistorySession {
		/** z. B. "Revenant Horror" */
		public String type;
		/** Fortlaufende Nummer pro Slayer-Typ (1, 2, 3 …). */
		public int number;
		/** z. B. "Revenant Horror V" */
		public String category;
		public long start;
		public long end;
		public Data data = new Data();
	}

	public static final int MAX_HISTORY = 10;

	private static final class SaveFile {
		Map<String, Data> slayerProfitData = new LinkedHashMap<>();
		/** Pro Slayer-Typ die letzten abgeschlossenen Sessions, neueste zuerst. */
		Map<String, List<HistorySession>> history = new LinkedHashMap<>();
		Map<String, Integer> historyCounter = new HashMap<>();
		Map<String, DisplayMode> displayModes = new HashMap<>();
		ItemPriceSource priceSource = ItemPriceSource.BAZAAR_INSTANT_BUY;
		/** Genaue Spawn-Kosten pro Kategorie, gemessen über die Purse (z. B. "Revenant Horror III" → 18240). */
		Map<String, Long> exactCosts = new HashMap<>();
	}

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("hypixelslayer_profit.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static SaveFile saved = new SaveFile();
	private static final Map<String, Data> sessions = new HashMap<>();
	/** Beginn der laufenden Session pro Kategorie (erstes Tracker-Ereignis). */
	private static final Map<String, Long> sessionStarts = new HashMap<>();
	private static boolean dirty = false;
	private static int tickCounter = 0;

	private static String category = "";
	private static String baseSlayerType = "";

	// ------------------------------------------------------------------ Zugriff

	public static boolean isEnabled() {
		return SlayerConfig.get(SlayerOptions.PROFIT_ENABLED);
	}

	/** SkyHanni shouldShowDisplay(): aktiviert und im passenden Gebiet. */
	public static boolean shouldShowDisplay() {
		return isEnabled() && SlayerQuestApi.isInCorrectArea && !category.isEmpty();
	}

	/** Aktiviert und ein Slayer wird getrackt, egal in welchem Gebiet. */
	public static boolean hasCategory() {
		return isEnabled() && !category.isEmpty();
	}

	public static String category() {
		return category;
	}

	public static String trackerName() {
		return category + " Profit-Tracker";
	}

	public static Data total() {
		return category.isEmpty() ? null : saved.slayerProfitData.computeIfAbsent(category, k -> new Data());
	}

	/** Gesamt-Daten einer beliebigen Kategorie ("Revenant Horror V"), null wenn noch nie gespielt. */
	public static Data totalFor(String cat) {
		return saved.slayerProfitData.get(cat);
	}

	/** Gemessene genaue Spawn-Kosten einer Kategorie, 0 = unbekannt. */
	public static long exactCost(String cat) {
		return saved.exactCosts.getOrDefault(cat, 0L);
	}

	public static Data session() {
		return category.isEmpty() ? null : sessions.computeIfAbsent(category, k -> new Data());
	}

	public static DisplayMode displayMode() {
		return saved.displayModes.getOrDefault(trackerName(), DisplayMode.TOTAL);
	}

	public static void setDisplayMode(DisplayMode mode) {
		saved.displayModes.put(trackerName(), mode);
		dirty = true;
	}

	public static Data displayed() {
		return displayMode() == DisplayMode.TOTAL ? total() : session();
	}

	public static ItemPriceSource priceSource() {
		return saved.priceSource;
	}

	public static void setPriceSource(ItemPriceSource source) {
		saved.priceSource = source;
		dirty = true;
	}

	/** Änderung auf Gesamt und Session anwenden und die Uptime starten (SkyHanniTracker.modify). */
	public static void modify(Consumer<Data> fn) {
		Data t = total(), s = session();
		if (t == null) return;
		fn.accept(t);
		fn.accept(s);
		io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SessionGoals.track(category, fn);
		sessionStarts.putIfAbsent(category, System.currentTimeMillis());
		startSessionUptime();
		dirty = true;
	}

	// ------------------------------------------------------------------ Profit-Historie

	/** Die letzten abgeschlossenen Sessions eines Slayer-Typs ("Revenant Horror"), neueste zuerst. */
	public static List<HistorySession> history(String type) {
		return saved.history.getOrDefault(type, List.of());
	}

	/** Session einer Kategorie beenden: in die Historie eintragen (wenn etwas passiert ist) und leeren. */
	private static void archiveSession(String cat) {
		Data d = sessions.remove(cat);
		Long start = sessionStarts.remove(cat);
		if (d == null || isEmpty(d)) return;
		d.stopwatch().pause();
		int space = cat.lastIndexOf(' ');
		String type = space > 0 ? cat.substring(0, space) : cat;

		HistorySession h = new HistorySession();
		h.type = type;
		h.category = cat;
		h.number = saved.historyCounter.merge(type, 1, Integer::sum);
		h.start = start != null ? start : System.currentTimeMillis();
		h.end = System.currentTimeMillis();
		h.data = d;
		List<HistorySession> list = saved.history.computeIfAbsent(type, k -> new java.util.ArrayList<>());
		list.add(0, h);
		while (list.size() > MAX_HISTORY) list.remove(list.size() - 1);
		dirty = true;
		SlayerQuestApi.debug("Session gespeichert: " + cat + " #" + h.number);
	}

	private static boolean isEmpty(Data d) {
		return d.items.isEmpty() && d.usedItems.isEmpty() && d.slayerCompletedCount == 0 && d.slayerSpawnCost == 0;
	}

	/** Server verlassen oder Spiel beendet: alle laufenden Sessions in die Historie übernehmen. */
	public static void onDisconnect() {
		for (String cat : new java.util.ArrayList<>(sessions.keySet())) archiveSession(cat);
		BankGuard.onDisconnect();
		save();
	}

	/** Profit eines Datensatzes wie in der Anzeige: Drops − Spawn-Kosten − verbrauchte Items. */
	public static double profit(Data d, ItemPriceSource source) {
		boolean excludeHidden = SlayerConfig.get(SlayerOptions.PROFIT_EXCLUDE_HIDDEN);
		double profit = 0;
		for (Map.Entry<String, TrackedItem> e : d.items.entrySet()) {
			if (e.getValue().hidden && excludeHidden) continue;
			profit += itemValue(e.getKey(), e.getValue().totalAmount, source);
		}
		profit += d.slayerSpawnCost;
		for (Map.Entry<String, Long> e : d.usedItems.entrySet()) profit -= itemValue(e.getKey(), e.getValue(), source);
		return profit;
	}

	public static double itemValue(String id, long amount, ItemPriceSource source) {
		double pricePer = SkyblockItems.COIN.equals(id) ? 1.0 : SkyblockItems.getPrice(id, source);
		return (long) (pricePer * amount);
	}

	// ------------------------------------------------------------------ Uptime und AFK

	public static void startSessionUptime() {
		Data t = total(), s = session();
		if (t == null) return;
		t.stopwatch().start(true);
		s.stopwatch().start(true);
		io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SessionGoals.startUptime(category);
	}

	public static void pauseSessionUptime() {
		Data t = total(), s = session();
		if (t == null) return;
		t.stopwatch().pause();
		s.stopwatch().pause();
		io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SessionGoals.pauseUptime(category);
		dirty = true;
	}

	public static boolean isPaused() {
		Data d = displayed();
		return d != null && d.stopwatch().isPaused();
	}

	/** AFK-Timer aus den Einstellungen (SkyHanni "AFK timeout", 15–900 s). */
	private static void checkAfk() {
		Data shown = displayed();
		if (shown == null || shown.stopwatch().isPaused()) return;
		long afkTime = total().stopwatch().getLapTime();
		long timeout = SlayerConfig.getInt(SlayerOptions.PROFIT_AFK_TIMEOUT) * 1000L;
		if (afkTime < 0 || afkTime > timeout) pauseSessionUptime();
	}

	public static void tick() {
		if (++tickCounter % 10 == 0) checkAfk();
		if (tickCounter % (20 * 30) == 0 && dirty) save();
	}

	// ------------------------------------------------------------------ Ereignisse

	public static void onSlayerChange(String newCategory) {
		category = newCategory;
		int space = category.lastIndexOf(' ');
		baseSlayerType = space > 0 ? category.substring(0, space) : category;
	}

	public static void onSlayerQuestComplete() {
		modify(d -> d.slayerCompletedCount++);
	}

	public static void onChat(String cleanMessage) {
		Matcher m = AUTO_SLAYER_BANK.matcher(cleanMessage);
		if (m.find()) {
			try {
				// Die Bank-Meldung rundet ("18.2k" statt 18.240): bekannten genauen Preis nehmen, wenn er dazu passt
				long cost = Math.round(PurseApi.parse(m.group("coins")));
				Long exact = saved.exactCosts.get(category);
				if (exact != null && Math.abs(exact - cost) <= 50) cost = exact;
				// Bank-Wächter zählt unabhängig davon, ob der Profit-Tracker an ist
				BankGuard.onWithdraw(cost, category);
				if (isEnabled()) addSlayerCosts(-cost);
			} catch (NumberFormatException ignored) {}
		}
	}

	public static void onPurseChange(double coins, PurseApi.Cause cause) {
		if (!isEnabled()) return;
		if (cause == PurseApi.Cause.GAIN_MOB_KILL && SlayerQuestApi.isInCorrectArea) {
			if (coins >= 100_000) {
				SlayerQuestApi.debug("Mob-Kill-Coins zu hoch, ignoriert: " + coins);
				return;
			}
			tryAddItem(SkyblockItems.COIN, (int) coins, false);
		}
		if (cause == PurseApi.Cause.LOSE_SLAYER_QUEST_STARTED) {
			if (coins < -350_000 || coins > 0) {
				SlayerQuestApi.debug("Falsche Spawn-Kosten, ignoriert: " + coins);
				return;
			}
			// Fallen im selben Moment Mob-Coins an, ist der Purse-Abzug etwas zu klein (z. B. 45.274 statt 45.600):
			// liegt er nahe am bekannten genauen Preis, diesen nehmen, sonst den Abzug als neuen genauen Preis merken.
			long cost = Math.round(-coins);
			Long exact = saved.exactCosts.get(category);
			if (exact != null && Math.abs(exact - cost) <= 1000) {
				cost = exact;
			} else if (!category.isEmpty()) {
				saved.exactCosts.put(category, cost);
			}
			addSlayerCosts(-cost);
		}
	}

	private static void addSlayerCosts(double price) {
		if (price >= 0) return; // Spawn-Kosten können nicht positiv sein
		SlayerQuestApi.debug("Spawn-Kosten: " + price);
		modify(d -> d.slayerSpawnCost += (long) price);
	}

	/** Ein Verbrauchs-Item wurde benutzt (Shuriken geworfen, Gummy Polar Bear gegessen). */
	public static void onItemUsed(String id, int amount) {
		if (!isEnabled() || !SlayerQuestApi.hasActiveQuest() || total() == null) return;
		SlayerQuestApi.debug("Verbraucht: " + amount + "x " + id + " (" + category + ")");
		modify(d -> d.usedItems.merge(id, (long) amount, Long::sum));
	}

	public static void onItemAdd(String id, int amount, ItemAddManager.Source source) {
		if (!isEnabled()) return;
		if (!SlayerQuestApi.isInCorrectArea) return;
		if (!SlayerQuestApi.hasActiveQuest()) return;
		tryAddItem(id, amount, source == ItemAddManager.Source.COMMAND);
	}

	private static void tryAddItem(String id, int amount, boolean command) {
		if (!isAllowedItem(id) && !SkyblockItems.COIN.equals(id)) {
			SlayerQuestApi.debug("Nicht-Slayer-Item ignoriert: '" + id + "' '" + category + "'");
			return;
		}
		if (total() == null) return;
		SlayerQuestApi.debug("+" + amount + " " + id + " (" + category + ")");
		modify(d -> d.addItem(id, amount, command));
	}

	/**
	 * Eigene Erweiterung der SkyHanni-Whitelist: alle Drops der Mobs, die in den Slayer-Gebieten für die Quest-XP zählen
	 * (laut Hypixel-SkyBlock-Wiki, Stand Dez. 2026; IDs aus der Hypixel-Item-API).
	 */
	private static final Map<String, List<String>> EXTRA_ITEMS = Map.of(
			// Graveyard Zombie, Zombie Villager, Crypt Ghoul, Golden Ghoul
			"Revenant Horror", List.of("ROTTEN_FLESH", "ENCHANTED_ROTTEN_FLESH", "POISONOUS_POTATO", "POTATO_ITEM", "CARROT_ITEM",
					"GOLD_INGOT", "ENCHANTED_GOLD", "GOLDEN_POWDER", "GHOUL;3", "GHOUL;4"),
			// Spinnen im Spider's Den, Flaming Spider in der Burning Desert, Spider Jockey
			"Tarantula Broodfather", List.of("STRING", "ENCHANTED_STRING", "SPIDER_EYE", "ENCHANTED_SPIDER_EYE", "BURNING_EYE",
					"BONE", "DYE_CYCLAMEN"),
			// Wolf, Old Wolf (Ruins); Pack Spirit, Howling Spirit, Soul of the Alpha (Howling/Soul/Spirit Cave)
			"Sven Packmaster", List.of("BONE", "ENCHANTED_BONE", "WOLF_TALISMAN", "HOUND;3", "HOUND;4",
					"LOG_2", "LOG_2-1", "LOG-3", "ENCHANTED_ACACIA_LOG", "ENCHANTED_DARK_OAK_LOG", "ENCHANTED_JUNGLE_LOG",
					"WEAK_WOLF_CATALYST", "PET_ITEM_FORAGING_SKILL_BOOST_RARE", "PARK_CAVE_TRAVEL_SCROLL",
					// Restless Cave auf Moonglade (0.28): Feigen-/Mangrovenholz der Wölfe, Strong Wolf Catalyst (gemessen 09.12.2026)
					"FIG_LOG", "ENCHANTED_FIG_LOG", "MANGROVE_LOG", "ENCHANTED_MANGROVE_LOG", "STRONG_WOLF_CATALYST"),
			// Enderman, Zealot, Zealot Bruiser, Voidling Fanatic, Voidling Extremist
			"Voidgloom Seraph", List.of("ENDER_PEARL", "ENCHANTED_ENDER_PEARL", "ENCHANTED_EYE_OF_ENDER", "ENCHANTED_ENDSTONE",
					"ENCHANTED_OBSIDIAN", "CRYSTAL_FRAGMENT", "SUMMONING_EYE", "ENDERMAN_CORTEX_REWRITER",
					"END_HELMET", "END_CHESTPLATE", "END_LEGGINGS", "END_BOOTS", "ENDER_NECKLACE",
					"ENDERMAN;1", "ENDERMAN;2", "ENDERMAN;3", "ENDERMAN;4", "DYE_PEARLESCENT"),
			// Blaze, Mutated Blaze, Bezal (Stronghold); Smoldering Blaze, Millennia-Aged Blaze (Smoldering Tomb)
			"Inferno Demonlord", List.of("BLAZE_ROD", "ENCHANTED_BLAZE_ROD", "ENCHANTED_BLAZE_POWDER", "BLAZE_ASHES",
					"MUTATED_BLAZE_ASHES", "MILLENIA_OLD_BLAZE_ASHES", "RAMPART_BOOTS", "BEZOS", "NETHERRACK_LOOKING_SUNSHADE",
					"FIRE_ASPECT;3", "DYE_CYCLAMEN"),
			// Thrall, Fledgling, Splatter (Stillgore Château)
			"Riftstalker Bloodfiend", List.of("HEMOVIBE", "VAMPIRIC_MELON", "SPLATTER_CRUX"));

	private static final List<String> SLAYER_TYPES = List.of("Revenant Horror", "Tarantula Broodfather", "Sven Packmaster",
			"Voidgloom Seraph", "Inferno Demonlord", "Riftstalker Bloodfiend");

	/**
	 * Slayer-Typ, zu dessen Drops das Item gehört (Whitelist aus dem SkyHanni-Repo + eigene Erweiterung), oder null.
	 * Gemeinsame Items (z. B. Paragon Shard) gehören zum ersten passenden Slayer.
	 */
	public static String slayerTypeOf(String id) {
		if (id == null || SkyblockItems.COIN.equals(id)) return null;
		for (String type : SLAYER_TYPES) {
			List<String> allowed = SkyblockItems.allowedItems(type);
			if (allowed != null && allowed.contains(id)) return type;
		}
		for (String type : SLAYER_TYPES) {
			if (EXTRA_ITEMS.getOrDefault(type, List.of()).contains(id)) return type;
		}
		return null;
	}

	private static boolean isAllowedItem(String id) {
		if (EXTRA_ITEMS.getOrDefault(baseSlayerType, List.of()).contains(id)) return true;
		List<String> allowed = SkyblockItems.allowedItems(baseSlayerType);
		return allowed != null && allowed.contains(id);
	}

	// ------------------------------------------------------------------ Bedienung im Inventar

	/** Klick auf ein Item: aus- bzw. einblenden, in beiden Ansichten (SkyHanni: modify { toggleItemHide }). */
	public static void toggleHidden(String id, boolean currentlyHidden) {
		modifyExisting(d -> d.items.computeIfAbsent(id, k -> new TrackedItem()).hidden = !currentlyHidden);
	}

	public static void removeItem(String id) {
		String name = SkyblockItems.displayName(id);
		modifyExisting(d -> d.items.remove(id));
		SlayerTracker.chat(Component.literal(Lang.t(name + " aus dem " + trackerName() + " entfernt.",
				"Removed " + name + " from " + trackerName() + ".")).withStyle(ChatFormatting.YELLOW));
	}

	/** Nur bestehende Daten ändern (Ausblenden/Entfernen per Klick), ohne die Uptime zu starten. */
	private static void modifyExisting(Consumer<Data> fn) {
		Data t = total(), s = session();
		if (t == null) return;
		fn.accept(t);
		fn.accept(s);
		io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SessionGoals.track(category, fn);
		dirty = true;
	}

	private static long sessionResetTime = 0;

	/** Session zurücksetzen: sie wird beendet und in der Profit-Historie gespeichert. */
	public static void resetSession() {
		if (System.currentTimeMillis() - sessionResetTime <= 3000) return;
		sessionResetTime = System.currentTimeMillis();
		if (category.isEmpty()) return;
		archiveSession(category);
		save();
		SlayerTracker.chat(Component.literal(Lang.t(
				"Session des " + trackerName() + " beendet und in der Profit-Historie gespeichert!",
				"Session of the " + trackerName() + " ended and saved to the profit history!")).withStyle(ChatFormatting.YELLOW));
	}

	// ------------------------------------------------------------------ Befehl /slayer profit reset

	private static long confirmUntil = 0;

	public static void resetCommand() {
		if (category.isEmpty()) {
			SlayerTracker.chat(Component.literal(Lang.t("Keine aktuellen Slayer-Daten gefunden! ", "No current slayer data found! "))
					.withStyle(ChatFormatting.RED)
					.append(Component.literal(Lang.t(
							"Geh in ein Slayer-Gebiet und starte den Slayer-Typ, dessen Daten du zurücksetzen willst.",
							"Go to a slayer area and start the specific slayer type you want to reset the data of."))
							.withStyle(ChatFormatting.YELLOW)));
			return;
		}
		confirmUntil = System.currentTimeMillis() + 60_000;
		SlayerTracker.chat(Component.literal(Lang.t("Willst du den gesamten " + trackerName() + " wirklich zurücksetzen? ",
						"Are you sure you want to reset your total " + trackerName() + "? "))
				.withStyle(ChatFormatting.YELLOW)
				.append(Component.literal(Lang.t("[Hier klicken zum Bestätigen]", "[Click here to confirm]"))
						.withStyle(s -> s.withColor(ChatFormatting.RED)
						.withBold(true).withClickEvent(new ClickEvent.RunCommand("/slayer profit reset confirm")))));
	}

	public static void resetConfirmed() {
		if (System.currentTimeMillis() > confirmUntil || category.isEmpty()) return;
		confirmUntil = 0;
		total().reset();
		save();
		SlayerTracker.chat(Component.literal(Lang.t("Gesamter " + trackerName() + " zurückgesetzt!",
				"Reset total " + trackerName() + "!")).withStyle(ChatFormatting.YELLOW));
	}

	// ------------------------------------------------------------------ Speichern

	public static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader reader = Files.newBufferedReader(FILE)) {
			SaveFile loaded = GSON.fromJson(reader, SaveFile.class);
			if (loaded == null) return;
			if (loaded.slayerProfitData == null) loaded.slayerProfitData = new LinkedHashMap<>();
			if (loaded.displayModes == null) loaded.displayModes = new HashMap<>();
			if (loaded.priceSource == null) loaded.priceSource = ItemPriceSource.BAZAAR_INSTANT_BUY;
			if (loaded.history == null) loaded.history = new LinkedHashMap<>();
			if (loaded.historyCounter == null) loaded.historyCounter = new HashMap<>();
			if (loaded.exactCosts == null) loaded.exactCosts = new HashMap<>();
			List<Data> all = new java.util.ArrayList<>(loaded.slayerProfitData.values());
			for (List<HistorySession> list : loaded.history.values()) for (HistorySession h : list) {
				if (h.data == null) h.data = new Data();
				all.add(h.data);
			}
			for (Data d : all) {
				if (d.items == null) d.items = new HashMap<>();
				if (d.usedItems == null) d.usedItems = new HashMap<>();
			}
			saved = loaded;
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht lesen.", FILE, e);
		}
	}

	public static void save() {
		dirty = false;
		for (Data d : saved.slayerProfitData.values()) d.prepareSave();
		for (List<HistorySession> list : saved.history.values()) for (HistorySession h : list) h.data.prepareSave();
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(saved, writer);
			}
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht speichern.", FILE, e);
		}
	}

	/** Für das Ereignis-Routing: Chat-Nachricht an alle Teile des Trackers verteilen. */
	public static void routeChat(Component message, boolean overlay) {
		if (overlay) return;
		// Hypixel schickt manche Meldungen als mehrzeiligen Block
		for (String raw : message.getString().split("\\R")) {
			String clean = Sidebar.clean(raw);
			if (clean.isEmpty()) continue;
			SlayerQuestApi.onChat(clean);
			PurseApi.onChat(clean);
			onChat(clean);
			UsedItemTracker.onChat(clean);
			io.github.virtualplaygroundv1.hypixelslayer.client.slayer.RngMeter.onChat(clean);
			RareDropEffects.onChat(clean);
			io.github.virtualplaygroundv1.hypixelslayer.client.slayer.LuckStats.onChat(clean);
			io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerLevels.onChat(clean);
			io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.onChat(clean);
			io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.BossHelper.onChat(clean);
		}
		ItemAddManager.onChat(message);
	}
}
