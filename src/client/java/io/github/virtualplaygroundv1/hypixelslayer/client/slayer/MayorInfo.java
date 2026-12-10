package io.github.virtualplaygroundv1.hypixelslayer.client.slayer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.AlertHud;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Aktueller Mayor und Minister aus Hypixels öffentlicher Wahl-Schnittstelle (ohne Schlüssel, ohne Spielerdaten).
 * Für Slayer zählt nur Aatrox: Slayer XP Buff (+25 % XP), SLASHED Pricing (Quests halber Preis), Pathfinder (seltene Drops).
 */
public final class MayorInfo {
	private MayorInfo() {}

	private static final String URL = "https://api.hypixel.net/v2/resources/skyblock/election";
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("hypixelslayer_mayor.txt");
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
	private static ScheduledExecutorService executor;

	/** Wer die Slayer-Perks hat ("Aatrox" oder null) und ob als Minister. */
	private static volatile String holder = null;
	private static volatile boolean minister = false;
	private static volatile boolean xpBuff = false, slashed = false, pathfinder = false;
	/** Neue Perks, die im nächsten Tick gemeldet werden ("" = Perks enden), null = nichts zu melden. */
	private static volatile String pendingAlert = null;

	public static void start() {
		if (executor != null) return;
		executor = Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "HypixelSlayer-Mayor");
			t.setDaemon(true);
			return t;
		});
		executor.scheduleAtFixedRate(MayorInfo::load, 3, 30 * 60, TimeUnit.SECONDS);
	}

	/** +25 % Slayer-XP aktiv? */
	public static boolean slayerXpBuff() { return xpBuff; }

	/** Kurzer Text für das HUD, null = keine Slayer-Perks. */
	public static String hudText() {
		if (holder == null) return null;
		List<String> parts = new ArrayList<>();
		parts.add(holder + (minister ? Lang.t(" (Minister)", " (minister)") : ""));
		if (xpBuff) parts.add(Lang.t("+25 % XP", "+25 % XP"));
		if (slashed) parts.add(Lang.t("Quests ½ Preis", "quests ½ price"));
		if (pathfinder) parts.add(Lang.t("mehr seltene Drops", "more rare drops"));
		return String.join(" · ", parts);
	}

	private static void load() {
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(URL)).timeout(Duration.ofSeconds(60))
					.header("User-Agent", "HypixelSlayerMod").GET().build();
			HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
			JsonObject root = JsonParser.parseString(response.body()).getAsJsonObject();
			JsonObject mayor = root.has("mayor") ? root.getAsJsonObject("mayor") : null;
			boolean xp = false, sl = false, pf = false, asMinister = false;
			String who = null;
			if (mayor != null && isAatrox(mayor)) {
				who = name(mayor);
				JsonArray perks = mayor.has("perks") ? mayor.getAsJsonArray("perks") : new JsonArray();
				for (JsonElement p : perks) {
					String n = perkName(p);
					xp |= n.contains("slayer xp");
					sl |= n.contains("slashed");
					pf |= n.contains("pathfinder");
				}
			}
			JsonObject min = mayor != null && mayor.has("minister") ? mayor.getAsJsonObject("minister") : null;
			if (who == null && min != null && isAatrox(min) && min.has("perk")) {
				who = name(min);
				asMinister = true;
				String n = perkName(min.get("perk"));
				xp = n.contains("slayer xp");
				sl = n.contains("slashed");
				pf = n.contains("pathfinder");
			}
			if (who != null && !xp && !sl && !pf) who = null;
			holder = who;
			minister = asMinister;
			xpBuff = xp;
			slashed = sl;
			pathfinder = pf;
			checkChange();
			if (SlayerConfig.get(SlayerOptions.DEBUG)) {
				HypixelSlayer.LOGGER.info("[Mayor] {} → Slayer-Perks: {}", mayor != null ? name(mayor) : "?", who == null ? "keine" : hudText());
			}
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Mayor konnte nicht geladen werden: {}", e.toString());
		}
	}

	private static boolean isAatrox(JsonObject o) {
		return name(o).toLowerCase(Locale.ROOT).contains("aatrox");
	}

	private static String name(JsonObject o) {
		return o.has("name") ? o.get("name").getAsString() : "";
	}

	private static String perkName(JsonElement p) {
		return p != null && p.isJsonObject() && p.getAsJsonObject().has("name")
				? p.getAsJsonObject().get("name").getAsString().toLowerCase(Locale.ROOT) : "";
	}

	/** Vergleicht mit dem zuletzt gespeicherten Stand; beim allerersten Laden wird nur gespeichert. */
	private static void checkChange() {
		String now = holder == null ? "" : (xpBuff ? "xp," : "") + (slashed ? "slashed," : "") + (pathfinder ? "pathfinder," : "");
		String before = null;
		try {
			if (Files.exists(FILE)) before = Files.readString(FILE).trim();
			Files.writeString(FILE, now);
		} catch (Exception ignored) {}
		if (before != null && !before.equals(now)) pendingAlert = now;
	}

	/** Jeden Tick: eine anstehende Aatrox-Meldung im Spiel-Thread anzeigen. */
	public static void tick() {
		String alert = pendingAlert;
		if (alert == null || Minecraft.getInstance().player == null) return;
		pendingAlert = null;
		if (!SlayerConfig.get(SlayerOptions.MAYOR_ALERT)) return;
		if (alert.isEmpty()) {
			AlertHud.show(Lang.t("Aatrox-Perks vorbei", "Aatrox perks ended"), Lang.t("Keine Slayer-Boni mehr", "No more slayer boosts"),
					SlayerOptions.alertColor(SlayerOptions.MAYOR_COLOR, AlertHud.COLOR_SPAWN_SOON));
			SlayerTracker.chat(Component.literal(Lang.t("Die Slayer-Perks von Aatrox sind vorbei.", "Aatrox's slayer perks have ended."))
					.withStyle(ChatFormatting.GOLD));
		} else {
			String text = hudText();
			AlertHud.show(Lang.t("Aatrox ist im Amt!", "Aatrox is in office!"), text != null ? text : "", SlayerOptions.alertColor(SlayerOptions.MAYOR_COLOR, AlertHud.COLOR_KILL));
			SlayerTracker.chat(Component.literal(Lang.t("Aatrox ist im Amt: ", "Aatrox is in office: ") + (text != null ? text : ""))
					.withStyle(ChatFormatting.GREEN));
		}
	}
}
