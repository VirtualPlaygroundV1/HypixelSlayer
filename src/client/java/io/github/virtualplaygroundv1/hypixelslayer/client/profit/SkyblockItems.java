/*
 * Portiert aus SkyHanni (ItemPriceUtils, HypixelBazaarFetcher, HypixelItemApi, ItemResolutionQuery,
 * SlayerProfitTracker.onRepoReload), https://github.com/hannibal2/SkyHanni
 * Original code: SkyHanni (https://github.com/SkyHanniStudios/SkyHanni), (c) the SkyHanni contributors, LGPL-2.1.
 * Translated from Kotlin to Java and modified for Hypixel Slayer (2026). This file is licensed under LGPL-2.1.
 */
package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.Sidebar;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Item-Namen (im NEU-Format wie bei SkyHanni, z. B. "SMITE;6", "GHOUL;3") und Preise.
 * Quellen wie bei SkyHanni: Hypixel-Bazaar, niedrigster BIN von EliteSkyblock, NPC-Preise aus der Hypixel-Item-API,
 * Bazaar-Namenszuordnung aus dem NEU-Repo und die Slayer-Whitelist aus dem SkyHanni-Repo.
 */
public final class SkyblockItems {
	private SkyblockItems() {}

	public static final String COIN = "SKYBLOCK_COIN";

	private static final String BAZAAR = "https://api.hypixel.net/v2/skyblock/bazaar";
	private static final String LOWEST_BIN = "https://api.eliteskyblock.com/resources/auctions/neu?mode=smooth";
	private static final String ITEMS = "https://api.hypixel.net/v2/resources/skyblock/items";
	private static final String BAZAAR_STOCKS = "https://raw.githubusercontent.com/NotEnoughUpdates/NotEnoughUpdates-REPO/master/constants/bazaarstocks.json";
	private static final String SLAYER_ITEMS = "https://raw.githubusercontent.com/SkyHanniStudios/SkyHanni-REPO/main/constants/SlayerProfitTrackerItems.json";

	private record BazaarData(double instantBuyPrice, double instantSellPrice) {}

	private static volatile Map<String, BazaarData> bazaar = Map.of();
	private static volatile Map<String, Long> lowestBins = Map.of();
	private static volatile Map<String, Double> npcPrices = Map.of();
	private static volatile Map<String, String> apiNames = Map.of();
	private static volatile Map<String, String> idsByName = Map.of();
	private static volatile Map<String, String> bazaarOverrides = Map.of();
	/** Slayer-Whitelist: "Revenant Horror" → erlaubte Items. */
	private static volatile Map<String, List<String>> slayerItems = Map.of();
	/** Im Spiel gesehene Namen (aus Inventar und Sacks), die sind am genauesten. */
	private static final Map<String, String> seenNames = new ConcurrentHashMap<>();

	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
	private static ScheduledExecutorService executor;

	public static void start() {
		if (executor != null) return;
		executor = Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "HypixelSlayer-Items");
			t.setDaemon(true);
			return t;
		});
		executor.execute(SkyblockItems::loadStatic);
		// SkyHanni lädt Bazaar und niedrigste BINs alle 2 Minuten
		executor.scheduleAtFixedRate(SkyblockItems::loadBazaar, 1, 120, TimeUnit.SECONDS);
		executor.scheduleAtFixedRate(SkyblockItems::loadLowestBins, 2, 120, TimeUnit.SECONDS);
	}

	// ------------------------------------------------------------------ Preise (ItemPriceUtils)

	/** Preis pro Stück; 0, wenn unbekannt. */
	public static double getPrice(String id, ItemPriceSource source) {
		Double p = getPriceOrNull(id, source);
		return p != null ? p : 0;
	}

	public static Double getPriceOrNull(String id, ItemPriceSource source) {
		if (COIN.equals(id)) return 1.0;
		if (id.equals("WISP_POTION")) return 20_000.0;
		if (source != ItemPriceSource.NPC_SELL) {
			BazaarData bz = bazaar.get(bazaarKey(id));
			if (bz != null) return source == ItemPriceSource.BAZAAR_INSTANT_BUY ? bz.instantBuyPrice() : bz.instantSellPrice();
			Long bin = lowestBins.get(id);
			if (bin != null && bin != -1L) return bin.doubleValue();
		}
		if (id.equals("GOLDEN_CARROT")) return 7.0;
		return getNpcPriceOrNull(id);
	}

	public static double getNpcPrice(String id) {
		Double p = getNpcPriceOrNull(id);
		return p != null ? p : 0;
	}

	private static Double getNpcPriceOrNull(String id) {
		if (id.equals("WISP_POTION")) return 20_000.0;
		return npcPrices.get(id);
	}

	/**
	 * Bazaar-Name eines Items. Attribut-Shards heißen im Bazaar nach ihrem Anzeigenamen
	 * ("Revenant Shard" = ATTRIBUTE_SHARD_UNDEAD_ESSENCE;1 → SHARD_REVENANT).
	 */
	public static String bazaarKey(String id) {
		if (id != null && id.startsWith("ATTRIBUTE_SHARD_")) {
			String name = displayName(id);
			if (name.endsWith(" Shard")) {
				String key = "SHARD_" + name.substring(0, name.length() - " Shard".length()).trim().toUpperCase(Locale.ROOT).replace(' ', '_');
				if (bazaar.containsKey(key)) return key;
			}
		}
		return id;
	}

	/** Wird das Item im Bazaar gehandelt? (Dann kann es nicht ins Auktionshaus.) */
	public static boolean onBazaar(String id) {
		return bazaar.containsKey(bazaarKey(id));
	}

	/** Bazaar-Sofortverkauf (höchster Kaufauftrag), null wenn nicht im Bazaar. */
	public static Double bazaarInstantSell(String id) {
		BazaarData bz = bazaar.get(bazaarKey(id));
		return bz != null ? bz.instantSellPrice() : null;
	}

	/** Bazaar-Verkaufsangebot (günstigstes aktuelles Angebot, das man unterbieten müsste), null wenn nicht im Bazaar. */
	public static Double bazaarSellOffer(String id) {
		BazaarData bz = bazaar.get(bazaarKey(id));
		return bz != null ? bz.instantBuyPrice() : null;
	}

	/** Niedrigster BIN im Auktionshaus, null wenn keiner bekannt. */
	public static Long lowestBin(String id) {
		Long bin = lowestBins.get(id);
		return bin != null && bin > 0 ? bin : null;
	}

	/** NPC-Verkaufspreis, null wenn der Händler das Item nicht kauft. */
	public static Double npcSellPrice(String id) {
		Double p = npcPrices.get(id);
		return p != null && p > 0 ? p : null;
	}

	public static boolean binsLoaded() {
		return !lowestBins.isEmpty();
	}

	public static boolean pricesLoaded() {
		return !bazaar.isEmpty();
	}

	/** Erlaubte Items für einen Slayer-Typ ("Revenant Horror"), null wenn (noch) unbekannt. */
	public static List<String> allowedItems(String baseSlayerType) {
		return slayerItems.get(baseSlayerType);
	}

	// ------------------------------------------------------------------ Namen (ItemResolutionQuery)

	private static final Pattern BAZAAR_ENCHANTMENT = Pattern.compile("ENCHANTMENT_(?<name>\\D*)_(?<tier>\\d+)");
	private static final Pattern DUPLEX = Pattern.compile("ULTIMATE_DUPLEX;(?<tier>\\d+)");

	/** NEU-Name eines Items im Inventar, oder null für Nicht-SkyBlock-Items. */
	public static String internalName(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return null;
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) return null;
		CompoundTag tag = data.copyTag();
		String id = tag.getStringOr("id", "");
		if (id.isEmpty()) return null;
		String name = id.toUpperCase(Locale.ROOT).replace(":", "-");
		String resolved = switch (name) {
			case "PET" -> resolvePet(tag);
			case "RUNE", "UNIQUE_RUNE" -> resolveSingle(tag, "runes", (k, v) -> k.toUpperCase(Locale.ROOT) + "_RUNE;" + v);
			case "ENCHANTED_BOOK" -> resolveSingle(tag, "enchantments", (k, v) -> fixEnchantmentName(k + ";" + v));
			case "ATTRIBUTE_SHARD" -> resolveSingle(tag, "attributes", (k, v) -> "ATTRIBUTE_SHARD_" + k.toUpperCase(Locale.ROOT) + ";" + v);
			case "POTION" -> resolvePotion(tag);
			case "ABICASE" -> "ABICASE_" + tag.getStringOr("model", "").toUpperCase(Locale.ROOT);
			default -> name;
		};
		if (resolved == null) return null;
		// Den echten Namen aus dem Spiel merken (für die Anzeige)
		if (!seenNames.containsKey(resolved)) seenNames.put(resolved, displayNameFromStack(resolved, stack));
		return resolved;
	}

	private interface KeyValue {
		String apply(String key, int value);
	}

	private static String resolveSingle(CompoundTag tag, String compound, KeyValue fn) {
		CompoundTag c = tag.getCompoundOrEmpty(compound);
		if (c.keySet().size() != 1) return null;
		String key = c.keySet().iterator().next();
		if (key.isEmpty()) return null;
		return fn.apply(key, c.getIntOr(key, 0));
	}

	private static String resolvePet(CompoundTag tag) {
		String petInfo = tag.getStringOr("petInfo", "");
		if (petInfo.isEmpty()) return null;
		try {
			JsonObject info = JsonParser.parseString(petInfo).getAsJsonObject();
			return info.get("type").getAsString().toUpperCase(Locale.ROOT) + ";" + petIndex(info.get("tier").getAsString());
		} catch (Exception e) {
			return null;
		}
	}

	private static int petIndex(String rarity) {
		return switch (rarity) {
			case "COMMON" -> 0;
			case "UNCOMMON" -> 1;
			case "RARE" -> 2;
			case "EPIC" -> 3;
			case "LEGENDARY" -> 4;
			case "MYTHIC" -> 5;
			default -> 6;
		};
	}

	private static String resolvePotion(CompoundTag tag) {
		String potion = tag.getStringOr("potion", "");
		int level = tag.getIntOr("potion_level", 0);
		String potionName = tag.getStringOr("potion_name", "").replace(" ", "_");
		String type = tag.getStringOr("potion_type", "");
		if (!potionName.isEmpty()) return "POTION_" + potionName.toUpperCase(Locale.ROOT) + ";" + level;
		if (!potion.isEmpty()) return "POTION_" + potion.toUpperCase(Locale.ROOT) + ";" + level;
		if (!type.isEmpty()) return "POTION_" + type.toUpperCase(Locale.ROOT);
		return "WATER_BOTTLE";
	}

	private static String fixEnchantmentName(String original) {
		String clean = original.toUpperCase(Locale.ROOT).replace("ULTIMATE_ULTIMATE_", "ULTIMATE_");
		Matcher m = DUPLEX.matcher(clean);
		return m.matches() ? "ULTIMATE_REITERATE;" + m.group("tier") : clean;
	}

	/** Hypixel-Bazaar-ID → NEU-Name (z. B. ENCHANTMENT_SMITE_6 → SMITE;6). */
	private static String transformBazaarId(String hypixelId) {
		String override = bazaarOverrides.get(hypixelId);
		if (override != null) return override;
		Matcher m = BAZAAR_ENCHANTMENT.matcher(hypixelId);
		if (m.matches()) return fixEnchantmentName(m.group("name") + ";" + m.group("tier"));
		return hypixelId.replace(":", "-");
	}

	/** NEU-Name zu einem Anzeigenamen (z. B. aus der Sacks-Meldung), oder null. */
	public static String fromItemName(String name) {
		String clean = Sidebar.clean(name).toLowerCase(Locale.ROOT);
		for (Map.Entry<String, String> e : seenNames.entrySet()) {
			if (e.getValue().equalsIgnoreCase(clean)) return e.getKey();
		}
		return idsByName.get(clean);
	}

	/** Anzeigename eines NEU-Namens. */
	public static String displayName(String id) {
		String seen = seenNames.get(id);
		if (seen != null) return seen;
		String api = apiNames.get(id);
		if (api != null) return api;
		int semi = id.indexOf(';');
		if (semi > 0) {
			String base = id.substring(0, semi);
			int level = parseInt(id.substring(semi + 1));
			if (base.startsWith("ATTRIBUTE_SHARD_")) return pretty(base.substring("ATTRIBUTE_SHARD_".length())) + " Shard";
			if (base.endsWith("_RUNE")) return pretty(base) + " " + roman(level);
			// Pets tragen die Seltenheit hinter dem ";", Bücher die Stufe
			return PETS.contains(base) ? pretty(base) + " (" + rarityName(level) + ")" : pretty(base) + " " + roman(level);
		}
		return pretty(id);
	}

	public static void rememberName(String id, String name) {
		if (id != null && name != null && !name.isBlank()) seenNames.putIfAbsent(id, Sidebar.clean(name));
	}

	private static String displayNameFromStack(String id, ItemStack stack) {
		String hover = Sidebar.clean(stack.getHoverName().getString());
		int semi = id.indexOf(';');
		if (semi > 0) {
			String base = id.substring(0, semi);
			int level = parseInt(id.substring(semi + 1));
			// Bücher heißen im Inventar nur "Enchanted Book" – Verzauberung aus dem Namen bilden
			if (hover.equals("Enchanted Book")) return pretty(base) + " " + roman(level);
			// Pets: "[Lvl 1] Ghoul" → "Ghoul (Episch)"
			if (hover.startsWith("[Lvl")) return hover.replaceFirst("^\\[Lvl \\d+] ", "") + " (" + rarityName(level) + ")";
		}
		return hover.replaceFirst("^◆ ", "");
	}

	/** Slayer-Pets aus der Whitelist (ohne NEU-Repo erkennen wir Pets an dieser Liste). */
	private static final java.util.Set<String> PETS = java.util.Set.of("GHOUL", "TARANTULA", "HOUND", "ENDERMAN", "WOLF");

	private static String rarityName(int index) {
		return switch (index) {
			case 0 -> io.github.virtualplaygroundv1.hypixelslayer.client.Lang.t("Gewöhnlich", "Common");
			case 1 -> io.github.virtualplaygroundv1.hypixelslayer.client.Lang.t("Ungewöhnlich", "Uncommon");
			case 2 -> io.github.virtualplaygroundv1.hypixelslayer.client.Lang.t("Selten", "Rare");
			case 3 -> io.github.virtualplaygroundv1.hypixelslayer.client.Lang.t("Episch", "Epic");
			case 4 -> io.github.virtualplaygroundv1.hypixelslayer.client.Lang.t("Legendär", "Legendary");
			case 5 -> io.github.virtualplaygroundv1.hypixelslayer.client.Lang.t("Mythisch", "Mythic");
			default -> "?";
		};
	}

	private static String pretty(String id) {
		StringBuilder sb = new StringBuilder();
		for (String part : id.toLowerCase(Locale.ROOT).split("_")) {
			if (part.isEmpty()) continue;
			if (!sb.isEmpty()) sb.append(' ');
			sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
		}
		return sb.toString();
	}

	private static String roman(int n) {
		String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
		return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
	}

	private static int parseInt(String s) {
		try {
			return Integer.parseInt(s);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	// ------------------------------------------------------------------ Laden

	private static void loadStatic() {
		try {
			Map<String, String> overrides = new HashMap<>();
			for (JsonElement el : get(BAZAAR_STOCKS).getAsJsonArray()) {
				JsonObject o = el.getAsJsonObject();
				overrides.put(o.get("stock").getAsString(), o.get("id").getAsString());
			}
			bazaarOverrides = overrides;
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("NEU-Bazaar-Zuordnung konnte nicht geladen werden: {}", e.toString());
		}
		try {
			Map<String, List<String>> map = new HashMap<>();
			JsonObject slayers = get(SLAYER_ITEMS).getAsJsonObject().getAsJsonObject("slayers");
			for (Map.Entry<String, JsonElement> e : slayers.entrySet()) {
				List<String> items = new ArrayList<>();
				for (JsonElement item : e.getValue().getAsJsonArray()) items.add(item.getAsString());
				map.put(e.getKey(), items);
			}
			slayerItems = map;
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Slayer-Item-Liste (SkyHanni-Repo) konnte nicht geladen werden: {}", e.toString());
		}
		try {
			Map<String, Double> npc = new HashMap<>();
			Map<String, String> names = new HashMap<>();
			Map<String, String> ids = new HashMap<>();
			JsonArray items = get(ITEMS).getAsJsonObject().getAsJsonArray("items");
			for (JsonElement el : items) {
				JsonObject item = el.getAsJsonObject();
				if (!item.has("id")) continue;
				String id = item.get("id").getAsString().replace(":", "-");
				if (item.has("npc_sell_price")) npc.put(id, item.get("npc_sell_price").getAsDouble());
				if (item.has("name")) {
					String name = Sidebar.clean(item.get("name").getAsString());
					names.put(id, name);
					ids.putIfAbsent(name.toLowerCase(Locale.ROOT), id);
				}
			}
			npcPrices = npc;
			apiNames = names;
			idsByName = ids;
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Hypixel-Item-Liste konnte nicht geladen werden: {}", e.toString());
		}
		loadBazaar();
	}

	private static void loadBazaar() {
		try {
			JsonObject products = get(BAZAAR).getAsJsonObject().getAsJsonObject("products");
			Map<String, BazaarData> map = new HashMap<>();
			for (Map.Entry<String, JsonElement> e : products.entrySet()) {
				JsonObject p = e.getValue().getAsJsonObject();
				JsonObject quick = p.getAsJsonObject("quick_status");
				if (quick == null || isEmpty(quick)) continue;
				double instantBuy = Double.MAX_VALUE, instantSell = 0;
				for (JsonElement s : p.getAsJsonArray("buy_summary")) instantBuy = Math.min(instantBuy, s.getAsJsonObject().get("pricePerUnit").getAsDouble());
				for (JsonElement s : p.getAsJsonArray("sell_summary")) instantSell = Math.max(instantSell, s.getAsJsonObject().get("pricePerUnit").getAsDouble());
				if (instantBuy == Double.MAX_VALUE) instantBuy = 0;
				map.put(transformBazaarId(e.getKey()), new BazaarData(instantBuy, instantSell));
			}
			boolean first = bazaar.isEmpty();
			bazaar = map;
			if (first) {
				HypixelSlayer.LOGGER.info("Profit-Tracker: {} Bazaar-Preise, {} NPC-Preise, Whitelist für {} Slayer geladen",
						map.size(), npcPrices.size(), slayerItems.size());
			}
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Bazaar-Preise konnten nicht geladen werden: {}", e.toString());
		}
	}

	private static boolean isEmpty(JsonObject q) {
		return q.get("sellPrice").getAsDouble() == 0 && q.get("sellVolume").getAsLong() == 0
				&& q.get("buyPrice").getAsDouble() == 0 && q.get("buyVolume").getAsLong() == 0;
	}

	private static void loadLowestBins() {
		try {
			Map<String, Long> map = new HashMap<>();
			for (Map.Entry<String, JsonElement> e : get(LOWEST_BIN).getAsJsonObject().entrySet()) {
				map.put(e.getKey(), e.getValue().getAsLong());
			}
			if (lowestBins.isEmpty()) HypixelSlayer.LOGGER.info("Profit-Tracker: {} Auktionshaus-Preise (niedrigster BIN) geladen", map.size());
			lowestBins = map;
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Niedrigste BINs konnten nicht geladen werden: {}", e.toString());
		}
	}

	private static JsonElement get(String url) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(60))
				.header("User-Agent", "HypixelSlayerMod")
				.GET().build();
		HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode() + " von " + url);
		return JsonParser.parseString(response.body());
	}
}
