package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.AlertHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Bank-Wächter fürs Auto-Slayer: zählt, was Auto-Slayer von der Bank abbucht ("Took 91.2k coins from your bank for
 * auto-slayer..."), pro Session (seit dem Betreten des Servers), Tag, Woche und Slayer, und warnt vor einem selbst gesetzten
 * Limit. Auto-Slayer abschalten kann die Mod nicht (das wäre automatisches Klicken in Menüs), sie warnt nur.
 * Gespeichert in config/hypixelslayer_bank.json.
 */
public final class BankGuard {
	private BankGuard() {}

	private static final int KEEP_DAYS = 90;

	/** Ein Tag: abgebuchte Coins und Anzahl Quests pro Kategorie ("Revenant Horror V"). */
	public static final class Day {
		public Map<String, Long> coins = new HashMap<>();
		public Map<String, Long> quests = new HashMap<>();

		public long total() {
			long n = 0;
			for (long v : coins.values()) n += v;
			return n;
		}

		public long totalFor(String type) {
			long n = 0;
			for (Map.Entry<String, Long> e : coins.entrySet()) if (type == null || e.getKey().startsWith(type)) n += e.getValue();
			return n;
		}

		public long questsFor(String type) {
			long n = 0;
			for (Map.Entry<String, Long> e : quests.entrySet()) if (type == null || e.getKey().startsWith(type)) n += e.getValue();
			return n;
		}
	}

	private static final class SaveFile {
		/** "2026-12-03" → Tag (sortiert). */
		TreeMap<String, Day> days = new TreeMap<>();
		/** Seit wann gezählt wird (System.currentTimeMillis). */
		long since = System.currentTimeMillis();
		/** Bis zu diesem Tag wurde schon vor dem Tageslimit gewarnt (80 % bzw. 100 %). */
		String warned80Day = "", warned100Day = "";
	}

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("hypixelslayer_bank.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static SaveFile saved = new SaveFile();

	/** Session = seit dem Betreten des Servers (wird beim Verlassen geleert). */
	private static long sessionCoins = 0, sessionQuests = 0;
	private static long sessionStart = 0;
	private static boolean warned80Session = false, warned100Session = false;

	// ------------------------------------------------------------------ Zugriff

	public static boolean enabled() {
		return SlayerConfig.get(SlayerOptions.BANK_GUARD);
	}

	public static long sessionCoins() {
		return sessionCoins;
	}

	public static long sessionQuests() {
		return sessionQuests;
	}

	public static long sessionStart() {
		return sessionStart;
	}

	public static String today() {
		return LocalDate.now().toString();
	}

	public static Day day(String date) {
		return saved.days.get(date);
	}

	public static TreeMap<String, Day> days() {
		return saved.days;
	}

	public static long since() {
		return saved.since;
	}

	/** Summe der letzten n Tage (heute eingeschlossen), optional nur ein Slayer-Typ. */
	public static long lastDays(int n, String type) {
		long sum = 0;
		LocalDate from = LocalDate.now().minusDays(n - 1L);
		for (Map.Entry<String, Day> e : saved.days.tailMap(from.toString(), true).entrySet()) sum += e.getValue().totalFor(type);
		return sum;
	}

	public static long allTime(String type) {
		long sum = 0;
		for (Day d : saved.days.values()) sum += d.totalFor(type);
		return sum;
	}

	public static long allTimeQuests(String type) {
		long sum = 0;
		for (Day d : saved.days.values()) sum += d.questsFor(type);
		return sum;
	}

	/** Limits in Coins (0 = aus). */
	public static long sessionLimit() {
		return SlayerConfig.getInt(SlayerOptions.BANK_LIMIT_SESSION) * 1_000_000L;
	}

	public static long dayLimit() {
		return SlayerConfig.getInt(SlayerOptions.BANK_LIMIT_DAY) * 1_000_000L;
	}

	// ------------------------------------------------------------------ Ereignisse

	/** Auto-Slayer hat von der Bank abgebucht (genauer Betrag, vom Profit-Tracker ermittelt). */
	public static void onWithdraw(long coins, String category) {
		if (coins <= 0 || !enabled()) return;
		if (sessionStart == 0) sessionStart = System.currentTimeMillis();
		sessionCoins += coins;
		sessionQuests++;
		String cat = category == null || category.isEmpty() ? "?" : category;
		Day d = saved.days.computeIfAbsent(today(), k -> new Day());
		d.coins.merge(cat, coins, Long::sum);
		d.quests.merge(cat, 1L, Long::sum);
		while (saved.days.size() > KEEP_DAYS) saved.days.pollFirstEntry();
		SlayerQuestApi.debug("Bank-Wächter: -" + coins + " (" + cat + "), Session " + sessionCoins + ", heute " + d.total());
		checkLimits(coins, d.total());
		save();
	}

	private static void checkLimits(long coins, long todayTotal) {
		long sLimit = sessionLimit(), dLimit = dayLimit();
		boolean overSession = sLimit > 0 && sessionCoins >= sLimit;
		boolean overDay = dLimit > 0 && todayTotal >= dLimit;
		String today = today();

		if (overSession || overDay) {
			// Über dem Limit: bei jeder weiteren Abbuchung erneut deutlich warnen
			boolean first = (overSession && !warned100Session) || (overDay && !today.equals(saved.warned100Day));
			if (overSession) warned100Session = true;
			if (overDay) saved.warned100Day = today;
			String which = overSession ? Lang.t("Session-Limit", "session limit") : Lang.t("Tageslimit", "daily limit");
			long used = overSession ? sessionCoins : todayTotal;
			long limit = overSession ? sLimit : dLimit;
			if (SlayerOptions.showChat(SlayerOptions.BANK_ALERT_LIMIT)) {
				SlayerTracker.chat(Component.literal(Lang.t(first ? "Bank-Limit erreicht! " : "Auto-Slayer bucht weiter ab! ",
								first ? "Bank limit reached! " : "Auto-slayer keeps withdrawing! "))
						.withStyle(ChatFormatting.RED, ChatFormatting.BOLD)
						.append(Component.literal(Format.fixedShort(used) + " / " + Format.fixedShort(limit) + " (" + which + "). "
										+ Lang.t("Schalte Auto-Slayer bei Maddox aus, wenn du aufhören willst.",
										"Turn off auto-slayer at Maddox if you want to stop."))
								.withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY))));
			}
			if (SlayerOptions.showPopup(SlayerOptions.BANK_ALERT_LIMIT)) {
				AlertHud.showImportant(Lang.t("Bank-Limit erreicht!", "Bank limit reached!"),
						Format.fixedShort(used) + " / " + Format.fixedShort(limit) + Lang.t(" von der Bank", " from the bank"), SlayerOptions.alertColor(SlayerOptions.BANK_ALERT_LIMIT_COLOR, AlertHud.COLOR_SPAWN));
			}
			if (SlayerConfig.active(SlayerOptions.BANK_WARN_SOUND)) {
				Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS, 0.6f));
			}
			return;
		}

		boolean near80Session = sLimit > 0 && sessionCoins >= sLimit * 0.8 && !warned80Session;
		boolean near80Day = dLimit > 0 && todayTotal >= dLimit * 0.8 && !today.equals(saved.warned80Day);
		if (near80Session || near80Day) {
			if (near80Session) warned80Session = true;
			if (near80Day) saved.warned80Day = today;
			long used = near80Session ? sessionCoins : todayTotal;
			long limit = near80Session ? sLimit : dLimit;
			String which = near80Session ? Lang.t("Session-Limit", "session limit") : Lang.t("Tageslimit", "daily limit");
			if (SlayerOptions.showChat(SlayerOptions.BANK_ALERT_80)) {
				SlayerTracker.chat(Component.literal(Lang.t("Bank-Wächter: 80 % vom " + which + " erreicht (",
								"Bank guard: 80 % of the " + which + " reached (") + Format.fixedShort(used) + " / " + Format.fixedShort(limit) + ").")
						.withStyle(ChatFormatting.GOLD));
			}
			if (SlayerOptions.showPopup(SlayerOptions.BANK_ALERT_80)) {
				AlertHud.show(Lang.t("80 % vom Bank-Limit!", "80 % of bank limit!"),
						Format.fixedShort(used) + " / " + Format.fixedShort(limit), SlayerOptions.alertColor(SlayerOptions.BANK_ALERT_80_COLOR, AlertHud.COLOR_SPAWN_SOON));
			}
			if (SlayerConfig.active(SlayerOptions.BANK_WARN_SOUND)) {
				Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 0.8f));
			}
		}
	}

	/** Server verlassen: Session beenden. */
	public static void onDisconnect() {
		sessionCoins = 0;
		sessionQuests = 0;
		sessionStart = 0;
		warned80Session = false;
		warned100Session = false;
	}

	public static void resetSession() {
		onDisconnect();
	}

	// ------------------------------------------------------------------ Speichern

	public static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader reader = Files.newBufferedReader(FILE)) {
			SaveFile loaded = GSON.fromJson(reader, new TypeToken<SaveFile>() {}.getType());
			if (loaded == null) return;
			if (loaded.days == null) loaded.days = new TreeMap<>();
			for (Day d : loaded.days.values()) {
				if (d.coins == null) d.coins = new HashMap<>();
				if (d.quests == null) d.quests = new HashMap<>();
			}
			if (loaded.warned80Day == null) loaded.warned80Day = "";
			if (loaded.warned100Day == null) loaded.warned100Day = "";
			saved = loaded;
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht lesen.", FILE, e);
		}
	}

	private static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(saved, writer);
			}
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht speichern.", FILE, e);
		}
	}
}
