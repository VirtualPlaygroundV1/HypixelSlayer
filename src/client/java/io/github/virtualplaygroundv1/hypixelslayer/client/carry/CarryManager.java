package io.github.virtualplaygroundv1.hypixelslayer.client.carry;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.AlertHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.PurseApi;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.Sidebar;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerLevels;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Carry-Tracker: Kunden, Aufträge, Zahlungen und Historie. Zählt Bosse der Kunden über das Schild "Spawned by: Name",
 * erkennt das Tier am Boss-Leben, Zahlungen über den Handel ("Trade completed with Name!" + "+ 500k coins").
 * Alles wird gespeichert (config/hypixelslayer_carries.json). Bedienung komplett über die GUI.
 */
public final class CarryManager {
	private CarryManager() {}

	// ------------------------------------------------------------------ Daten

	public static final class Order {
		public String category;
		public int requested;
		public int done = 0;
		/** Preis pro Boss beim Anlegen (mit Mengenrabatt). */
		public long pricePer;
		public long createdAt = System.currentTimeMillis();

		public long total() {
			return pricePer * requested;
		}

		public boolean finished() {
			return done >= requested;
		}
	}

	public static final class Customer {
		public String name;
		public List<Order> orders = new ArrayList<>();
		public long paid = 0;
		/** Letzte Kill-Zeiten in Sekunden (max. 50). */
		public List<Double> killTimes = new ArrayList<>();
		/** Abstände zwischen zwei Bossen in Sekunden (Kill + neu spawnen), für die Restzeit. */
		public List<Double> intervals = new ArrayList<>();
		public long lastBossAt = 0;
		public long addedAt = System.currentTimeMillis();
		public int wrongTier = 0;

		public long totalCost() {
			long n = 0;
			for (Order o : orders) n += o.total();
			return n;
		}

		public long open() {
			return totalCost() - paid;
		}

		public int requested() {
			int n = 0;
			for (Order o : orders) n += o.requested;
			return n;
		}

		public int done() {
			int n = 0;
			for (Order o : orders) n += Math.min(o.done, o.requested);
			return n;
		}

		/** Wert der schon erledigten Bosse. */
		public long doneValue() {
			long n = 0;
			for (Order o : orders) n += o.pricePer * Math.min(o.done, o.requested);
			return n;
		}

		public boolean allDone() {
			for (Order o : orders) if (!o.finished()) return false;
			return !orders.isEmpty();
		}

		public double avgKill() {
			return avg(killTimes);
		}

		public double avgInterval() {
			return avg(intervals);
		}

		/** Geschätzte Restzeit in Sekunden, -1 = unbekannt. */
		public double remainingSeconds() {
			int left = requested() - done();
			if (left <= 0) return 0;
			double per = avgInterval();
			return per > 0 ? per * left : -1;
		}
	}

	/** Ein abgeschlossener Auftrag für die Historie. */
	public static final class Record {
		public String customer;
		public String category;
		public int amount;
		public int done;
		public long total;
		public long start;
		public long end;
		public double avgKill = -1;
	}

	public static final class Payment {
		public String customer;
		public long amount;
		public long at;
		/** true = über den Handel erkannt, false = von Hand eingetragen. */
		public boolean trade;
	}

	private static final class SaveFile {
		List<Customer> customers = new ArrayList<>();
		/** Preis pro Boss je Kategorie ("Revenant Horror V" → 1.500.000). */
		Map<String, Long> prices = new LinkedHashMap<>();
		int bulkMin = 10;
		int bulkPercent = 0;
		List<Record> history = new ArrayList<>();
		List<Payment> payments = new ArrayList<>();
		/** Aktive Carry-Zeit pro Tag in ms ("2026-12-04" → …). */
		TreeMap<String, Long> carryMillis = new TreeMap<>();
	}

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("hypixelslayer_carries.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static SaveFile data = new SaveFile();
	private static final int MAX_HISTORY = 500, MAX_PAYMENTS = 2000;
	/** Zwei Bosse gelten als zusammenhängendes Carryen, wenn höchstens so viel Zeit dazwischen liegt. */
	private static final long ACTIVE_GAP = 5 * 60_000L;

	/** Boss-Leben pro Tier (aus den Boss-Menüs bei Maddox), für die Tier-Erkennung. */
	private static final Map<String, long[]> TIER_HP = Map.of(
			"Revenant Horror", new long[] {500, 20_000, 400_000, 1_500_000, 10_000_000},
			"Tarantula Broodfather", new long[] {2_500, 50_000, 1_000_000, 2_500_000, 10_000_000},
			// Seit 0.28 (2026-12-08) neue Werte, T5 "Packmaster Soul"
			"Sven Packmaster", new long[] {10_000, 500_000, 2_500_000, 10_000_000, 60_000_000},
			"Voidgloom Seraph", new long[] {300_000, 12_000_000, 50_000_000, 210_000_000},
			"Inferno Demonlord", new long[] {2_500_000, 10_000_000, 45_000_000, 150_000_000});

	// ------------------------------------------------------------------ Zugriff

	public static List<Customer> customers() {
		return data.customers;
	}

	public static Customer customer(String name) {
		for (Customer c : data.customers) if (c.name.equalsIgnoreCase(name)) return c;
		return null;
	}

	public static List<Record> history() {
		return data.history;
	}

	public static List<Payment> payments() {
		return data.payments;
	}

	public static long price(String category) {
		return data.prices.getOrDefault(category, 0L);
	}

	public static void setPrice(String category, long price) {
		if (price <= 0) data.prices.remove(category);
		else data.prices.put(category, price);
		save();
	}

	public static int bulkMin() {
		return data.bulkMin;
	}

	public static int bulkPercent() {
		return data.bulkPercent;
	}

	public static void setBulk(int min, int percent) {
		data.bulkMin = Math.max(1, min);
		data.bulkPercent = Math.max(0, Math.min(90, percent));
		save();
	}

	/** Preis pro Boss für eine Bestellung (Mengenrabatt ab bulkMin Bossen). */
	public static long priceFor(String category, int amount) {
		long base = price(category);
		if (data.bulkPercent > 0 && amount >= data.bulkMin) return Math.round(base * (100 - data.bulkPercent) / 100.0);
		return base;
	}

	public static long carryMillis(String day) {
		return data.carryMillis.getOrDefault(day, 0L);
	}

	public static long carryMillisSince(LocalDate from) {
		long n = 0;
		for (Map.Entry<String, Long> e : data.carryMillis.tailMap(from.toString(), true).entrySet()) n += e.getValue();
		return n;
	}

	public static long earnedSince(long millis) {
		long n = 0;
		for (Payment p : data.payments) if (p.at >= millis) n += p.amount;
		return n;
	}

	// ------------------------------------------------------------------ Bedienung (aus der GUI)

	public static Customer addCustomer(String name) {
		Customer c = customer(name);
		if (c != null) return c;
		c = new Customer();
		c.name = name;
		data.customers.add(c);
		save();
		return c;
	}

	public static void addOrder(Customer c, String category, int amount) {
		if (amount <= 0) return;
		// Gleiche Kategorie: Menge erhöhen
		for (Order o : c.orders) {
			if (o.category.equals(category)) {
				o.requested += amount;
				o.pricePer = priceFor(category, o.requested);
				save();
				return;
			}
		}
		Order o = new Order();
		o.category = category;
		o.requested = amount;
		o.pricePer = priceFor(category, amount);
		c.orders.add(o);
		save();
	}

	public static void changeDone(Customer c, Order o, int delta) {
		o.done = Math.max(0, o.done + delta);
		save();
	}

	public static void changeRequested(Customer c, Order o, int delta) {
		o.requested = Math.max(1, o.requested + delta);
		save();
	}

	public static void removeOrder(Customer c, Order o) {
		c.orders.remove(o);
		save();
	}

	public static void addPayment(Customer c, long amount, boolean trade) {
		if (amount == 0) return;
		c.paid += amount;
		Payment p = new Payment();
		p.customer = c.name;
		p.amount = amount;
		p.at = System.currentTimeMillis();
		p.trade = trade;
		data.payments.add(p);
		while (data.payments.size() > MAX_PAYMENTS) data.payments.removeFirst();
		save();
	}

	/** Kunde abschließen: Aufträge in die Historie übernehmen und Kunde entfernen. */
	public static void finishCustomer(Customer c) {
		for (Order o : c.orders) {
			Record r = new Record();
			r.customer = c.name;
			r.category = o.category;
			r.amount = o.requested;
			r.done = o.done;
			r.total = o.total();
			r.start = o.createdAt;
			r.end = System.currentTimeMillis();
			r.avgKill = c.avgKill();
			data.history.add(r);
		}
		while (data.history.size() > MAX_HISTORY) data.history.removeFirst();
		data.customers.remove(c);
		save();
	}

	/** Kunde ohne Spuren löschen (z. B. versehentlich angelegt): auch seine Zahlungen seit dem Anlegen zählen nicht mehr. */
	public static void deleteCustomer(Customer c) {
		data.payments.removeIf(p -> p.customer.equalsIgnoreCase(c.name) && p.at >= c.addedAt);
		data.customers.remove(c);
		save();
	}

	// ------------------------------------------------------------------ Online-Status

	public enum Presence { NEARBY, LOBBY, OFFLINE }

	public static Presence presence(String name) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return Presence.OFFLINE;
		for (Player p : mc.level.players()) {
			if (p.getName().getString().equalsIgnoreCase(name)) {
				return p.distanceTo(mc.player) < 40 ? Presence.NEARBY : Presence.LOBBY;
			}
		}
		for (String n : lobbyPlayers()) if (n.equalsIgnoreCase(name)) return Presence.LOBBY;
		return Presence.OFFLINE;
	}

	private static final Pattern PLAYER_NAME = Pattern.compile("^[A-Za-z0-9_]{3,16}$");

	/** Spieler in deiner Nähe zuerst, dann der Rest der Lobby (ohne dich selbst, ohne Hypixels Tab-Platzhalter). */
	public static List<String> lobbyPlayers() {
		Minecraft mc = Minecraft.getInstance();
		List<String> out = new ArrayList<>();
		if (mc.player == null || mc.level == null) return out;
		String me = mc.player.getName().getString();
		List<Player> near = new ArrayList<>(mc.level.players());
		near.sort((a, b) -> Double.compare(a.distanceTo(mc.player), b.distanceTo(mc.player)));
		for (Player p : near) {
			String n = p.getName().getString();
			if (!n.equalsIgnoreCase(me) && PLAYER_NAME.matcher(n).matches() && !out.contains(n) && p.getUUID().version() == 4) out.add(n);
		}
		if (mc.getConnection() != null) {
			for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
				if (info.getProfile().id().version() != 4) continue; // NPCs und Tab-Einträge haben keine echte Spieler-UUID
				String n = info.getProfile().name();
				if (!n.equalsIgnoreCase(me) && PLAYER_NAME.matcher(n).matches() && !out.contains(n)) out.add(n);
			}
		}
		return out;
	}

	// ------------------------------------------------------------------ Bosse der Kunden erkennen

	/** Ein beobachtetes Boss-Schild eines Kunden. */
	private static final class Tracked {
		String owner;
		long firstSeen;
		String type;
		long maxHp = -1;
		/** Zuletzt gesehenes aktuelles Leben (vor dem "/"), -1 = unbekannt. */
		long curHp = -1;
		/** Name eines Tier-5-Bosses gesehen ("Atoned Horror", "Conjoined Brood"). */
		boolean tier5Name = false;
		/** Wann das Schild verschwunden ist bzw. der Kill gemeldet wurde. */
		long endAt = 0;
		double lastDistSqr = 0;
		/** Zuletzt gelesener Boss-Timer in Sekunden ("02:57" → 177), -1 = noch keiner gesehen. */
		int timer = -1;
		/** Besitzer-Prüfung beim Spawn erledigt (mit oder ohne Ergebnis). */
		boolean ownerChecked = false;
		/** Schon gezählt (über 0 Leben, Verschwinden oder LOOT SHARE). */
		boolean counted = false;
		long countedAt = 0;
		/** Die LOOT-SHARE-Meldung zu diesem schon gezählten Boss kam bereits. */
		boolean lootConfirmed = false;
	}

	/** Spieler in deiner Party (aus den Party-Meldungen im Chat). Leer = unbekannt bzw. keine Party. */
	private static final java.util.Set<String> party = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
	/** Kürzlich gezählte Bosse, damit die LOOT-SHARE-Meldung danach nicht doppelt zählt. */
	private static final List<Tracked> recentCounted = new ArrayList<>();
	private static final Pattern TIMER = Pattern.compile("^(\\d{1,2}):(\\d{2})$");
	/** Ein frisch gespawnter Boss hat noch fast die volle Zeit (3:00) auf dem Timer. */
	private static final int FRESH_TIMER = 170;
	/** Höchstabstand Spieler ↔ frisch gespawnter Boss (Enderman-Spieler stehen oft weiter weg). */
	private static final int OWNER_RADIUS = 15;

	public static boolean inParty(String name) {
		return party.contains(name);
	}

	public static java.util.Set<String> party() {
		return java.util.Collections.unmodifiableSet(party);
	}

	private static final Map<Integer, Tracked> tracked = new HashMap<>();
	/** Verschwundene Schilder der letzten Sekunden (die LOOT-SHARE-Meldung kann kurz danach kommen). */
	private static final List<Tracked> ended = new ArrayList<>();
	private static final Map<Tracked, Long> endedAt = new HashMap<>();
	private static int scanTicks = 0;
	private static long lastStandDump = 0;
	private static final Pattern HP = Pattern.compile("([\\d.,]+[kKmMbB]?)❤");
	private static final Pattern CUR_HP = Pattern.compile("([\\d.,]+[kKmMbB]?)/[\\d.,]+[kKmMbB]?❤");

	public static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null || data.customers.isEmpty()) {
			tracked.clear();
			return;
		}
		long nowMs = System.currentTimeMillis();
		Iterator<Map.Entry<Integer, Tracked>> it = tracked.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, Tracked> e = it.next();
			Tracked t = e.getValue();
			Entity stand = mc.level.getEntity(e.getKey());
			if (stand == null || stand.isRemoved()) {
				it.remove();
				if (t.counted) continue;
				if (countable(t) && vanishLooksLikeKill(t)) {
					t.endAt = nowMs;
					count(t, "Schild verschwunden bei " + t.curHp + "/" + t.maxHp + " Leben");
				} else {
					// Verschwunden ohne erkennbaren Kill: vielleicht kommt noch die LOOT-SHARE-Meldung
					ended.add(t);
					endedAt.put(t, nowMs);
				}
				continue;
			}
			t.lastDistSqr = stand.distanceToSqr(mc.player);
			readBossPlate(mc, stand, t);
			readTimer(mc, stand, t);
			if (!t.ownerChecked) checkOwner(mc, stand, t, nowMs);
			// Boss auf 0 Leben: tot
			if (!t.counted && t.curHp == 0 && countable(t)) {
				t.endAt = nowMs;
				count(t, "0 Leben");
			}
		}
		ended.removeIf(t -> {
			boolean old = nowMs - endedAt.getOrDefault(t, 0L) > 15_000;
			if (old) endedAt.remove(t);
			return old;
		});
		recentCounted.removeIf(t -> nowMs - t.countedAt > 15_000);
		if (++scanTicks % 4 != 0) return;
		if (SlayerConfig.get(SlayerOptions.DEBUG) && nowMs - lastStandDump > 10_000) {
			lastStandDump = nowMs;
			dumpStands(mc);
		}
		// Hypixel zeigt kein "Spawned by"-Schild (in Tests nie gesehen). Daher jedes Slayer-Boss-Schild in der Nähe
		// beobachten ("[Lv377]  Atoned Horror 10M/10M❤"). Der Besitzer ist der Spieler, neben dem der Boss spawnt.
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (tracked.containsKey(entity.getId())) continue;
			if (entity.distanceToSqr(mc.player) > 40 * 40) continue;
			String text = Sidebar.entityText(entity).replace("\n", " ");
			if (!text.contains("❤") || typeOf(text) == null) continue;
			Tracked t = new Tracked();
			t.owner = spawnedBy(Sidebar.entityText(entity)); // falls Hypixel es doch mal zeigt
			t.ownerChecked = t.owner != null;
			t.firstSeen = nowMs;
			t.lastDistSqr = entity.distanceToSqr(mc.player);
			tracked.put(entity.getId(), t);
			readBossPlate(mc, entity, t);
			readTimer(mc, entity, t);
			debug("Boss-Schild gefunden: '" + text + "' (Timer " + t.timer + " s)");
			if (!t.ownerChecked) checkOwner(mc, entity, t, nowMs);
			// Schon tot gesehen (z. B. gerade erst in Sichtweite gekommen): nicht zählen, nur LOOT SHARE
			if (t.curHp == 0) t.counted = true;
		}
	}

	/** Darf dieser Boss ohne LOOT SHARE gezählt werden? Besitzer ist ein Kunde und (falls Party bekannt) in deiner Party. */
	private static boolean countable(Tracked t) {
		if (t.owner == null || customer(t.owner) == null) return false;
		return party.isEmpty() || party.contains(t.owner);
	}

	/** Schild verschwunden: Kill nur, wenn das Leben schon fast unten war und der Timer nicht abgelaufen ist. */
	private static boolean vanishLooksLikeKill(Tracked t) {
		return t.maxHp > 0 && t.curHp >= 0 && t.curHp <= t.maxHp * 0.15 && t.timer != 0;
	}

	/** Timer-Schild ("02:57") direkt am Boss lesen. */
	private static void readTimer(Minecraft mc, Entity plate, Tracked t) {
		for (Entity e : mc.level.getEntities(plate, plate.getBoundingBox().inflate(1.5, 3, 1.5))) {
			Matcher m = TIMER.matcher(Sidebar.entityText(e).trim());
			if (m.matches()) {
				t.timer = Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2));
				return;
			}
		}
	}

	/**
	 * Besitzer beim Spawn bestimmen: Ein Slayer-Boss spawnt direkt neben dem Spieler, der ihn beschworen hat. Das geht nur,
	 * solange der Timer noch fast voll ist; Bosse, die schon länger leben, bekommen keinen Besitzer (dann zählt nur LOOT SHARE).
	 */
	private static void checkOwner(Minecraft mc, Entity plate, Tracked t, long nowMs) {
		// Sicherste Quelle: Hypixels Schild "Name' SLAYER BOSS" direkt am Boss
		String tag = io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.BossHelper.ownerTag(mc, plate);
		if (tag != null) {
			t.ownerChecked = true;
			t.owner = tag;
			if (customer(tag) == null) debug("Boss von " + tag + " (Schild, kein Kunde): wird ignoriert");
			else if (!party.isEmpty() && !party.contains(tag)) debug("Boss von Kunde " + tag + " (Schild), aber nicht in deiner Party: wird ignoriert");
			else debug("Boss von Kunde " + tag + " (Schild \"SLAYER BOSS\", Party: " + party + ")");
			return;
		}
		if (t.timer < 0) {
			// Timer-Schild kommt evtl. einen Moment später; nach 2 s aufgeben
			if (nowMs - t.firstSeen > 2000) {
				t.ownerChecked = true;
				debug("Boss ohne Timer-Schild: Besitzer unbekannt, zählt nur über LOOT SHARE");
			}
			return;
		}
		t.ownerChecked = true;
		if (t.timer < FRESH_TIMER) {
			debug("Boss lief schon (Timer " + t.timer + " s): Besitzer unbekannt, zählt nur über LOOT SHARE");
			return;
		}
		Player nearest = null;
		double best = Double.MAX_VALUE;
		for (Player p : mc.level.players()) {
			if (p.getUUID().version() != 4) continue; // NPCs
			double dx = p.getX() - plate.getX(), dz = p.getZ() - plate.getZ();
			double d = dx * dx + dz * dz;
			if (d < best) {
				best = d;
				nearest = p;
			}
		}
		if (nearest == null || best > OWNER_RADIUS * OWNER_RADIUS) {
			debug("Frischer Boss, aber kein Spieler daneben: Besitzer unbekannt");
			return;
		}
		t.owner = nearest.getName().getString();
		String me = mc.player.getName().getString();
		if (t.owner.equalsIgnoreCase(me)) debug("Frischer Boss gehört dir selbst: zählt nicht als Carry");
		else if (customer(t.owner) == null) debug("Frischer Boss von " + t.owner + " (kein Kunde): wird ignoriert");
		else if (!party.isEmpty() && !party.contains(t.owner)) debug("Frischer Boss von Kunde " + t.owner + ", aber nicht in deiner Party: wird ignoriert");
		else debug("Frischer Boss von Kunde " + t.owner + " (" + Math.round(Math.sqrt(best)) + " m daneben, Party: " + party + ")");
	}

	private static void count(Tracked t, String how) {
		t.counted = true;
		t.countedAt = System.currentTimeMillis();
		recentCounted.add(t);
		debug("Kill gezählt für " + t.owner + " (" + how + ")");
		onCustomerBossKilled(t);
	}

	/** "… Spawned by: [MVP+] Name …" → "Name", sonst null. Der Text kann mehrzeilig sein. */
	private static String spawnedBy(String text) {
		for (String line : text.split("\n")) {
			int i = line.indexOf("Spawned by:");
			if (i < 0) continue;
			String owner = line.substring(i + "Spawned by:".length()).trim();
			if (owner.contains(" ")) owner = owner.substring(owner.lastIndexOf(' ') + 1);
			return owner.isEmpty() ? null : owner;
		}
		return null;
	}

	/** Debug: Boss-Schilder in der Nähe ins Log (um das Format fremder Bosse zu sehen), mit Entity-Art. */
	private static void dumpStands(Minecraft mc) {
		// Boss-relevante Schilder (Spawned by, Slayer-Namen, Timer) immer vollständig; normale Mobs nur die nächsten paar,
		// sonst verdrängen Crypt Ghouls die Boss-Schilder aus der Liste.
		List<String> boss = new ArrayList<>();
		List<Map.Entry<Double, String>> other = new ArrayList<>();
		for (Entity e : mc.level.entitiesForRendering()) {
			double d = e.distanceToSqr(mc.player);
			if (d > 30 * 30 || e == mc.player) continue;
			String n = Sidebar.entityText(e);
			if (n.isEmpty()) continue;
			String entry = e.getClass().getSimpleName() + " '" + n.replace("\n", " / ") + "' (" + Math.round(Math.sqrt(d)) + "m)";
			if (n.contains("Spawned") || typeOf(n) != null || n.contains("☠") || n.matches("(?s).*\\d\\d:\\d\\d.*")) {
				boss.add(entry);
			} else if (n.contains("❤")) {
				other.add(Map.entry(d, entry));
			}
		}
		other.sort(Map.Entry.comparingByKey());
		List<String> found = new ArrayList<>(boss);
		for (int i = 0; i < Math.min(3, other.size()); i++) found.add(other.get(i).getValue());
		if (!found.isEmpty()) debug("Schilder in der Nähe (" + boss.size() + " Boss): " + String.join(" | ", found));
	}

	/** Namensschild des Bosses beim "Spawned by"-Schild (oder im selben Text): Slayer-Typ und Leben (für das Tier). */
	private static void readBossPlate(Minecraft mc, Entity spawnedBy, Tracked t) {
		List<Entity> candidates = new ArrayList<>();
		candidates.add(spawnedBy);
		candidates.addAll(mc.level.getEntities(spawnedBy, spawnedBy.getBoundingBox().inflate(1.5, 4, 1.5)));
		for (Entity e : candidates) {
			String name = Sidebar.entityText(e).replace("\n", " ");
			if (name.isEmpty()) continue;
			String type = typeOf(name);
			if (type == null) continue;
			if (t.type == null) debug("Boss-Schild: '" + name + "'");
			t.type = type;
			Matcher m = HP.matcher(name);
			long hp = -1;
			while (m.find()) {
				try {
					hp = Math.max(hp, Math.round(PurseApi.parse(m.group(1))));
				} catch (NumberFormatException ignored) {}
			}
			if (hp > t.maxHp) t.maxHp = hp;
			Matcher cur = CUR_HP.matcher(name);
			if (cur.find()) {
				try {
					t.curHp = Math.round(PurseApi.parse(cur.group(1)));
				} catch (NumberFormatException ignored) {}
			}
			// Tier-5-Bosse haben eigene Namen
			if (name.contains("Atoned Horror") || name.contains("Conjoined Brood") || name.contains("Packmaster Soul")) t.tier5Name = true;
			return;
		}
	}

	private static String typeOf(String name) {
		if (name.contains("Revenant Horror") || name.contains("Atoned Horror")) return "Revenant Horror";
		if (name.contains("Tarantula Broodfather") || name.contains("Conjoined Brood")) return "Tarantula Broodfather";
		if (name.contains("Sven Packmaster") || name.contains("Packmaster Soul")) return "Sven Packmaster";
		if (name.contains("Voidgloom Seraph")) return "Voidgloom Seraph";
		if (name.contains("Inferno Demonlord")) return "Inferno Demonlord";
		if (name.contains("Bloodfiend")) return "Riftstalker Bloodfiend";
		return null;
	}

	/** Tier aus dem höchsten gesehenen Leben (nächstgelegener Wert der Tabelle), 0 = unbekannt. */
	private static int tierFromHp(String type, long hp) {
		long[] table = TIER_HP.get(type);
		if (table == null || hp <= 0) return 0;
		int best = 0;
		double bestDist = Double.MAX_VALUE;
		for (int i = 0; i < table.length; i++) {
			double d = Math.abs(Math.log(hp) - Math.log(table[i]));
			if (d < bestDist) {
				bestDist = d;
				best = i + 1;
			}
		}
		// Mehr als Faktor 3 daneben: lieber unbekannt
		return bestDist < Math.log(3) ? best : 0;
	}

	/**
	 * Hypixel meldet einen geholfenen Boss-Kill mit "LOOT SHARE You received loot for assisting Name!".
	 * Das ist das Zählsignal; Typ, Leben (Tier) und Kill-Zeit kommen vom "Spawned by"-Schild, falls es gefunden wurde.
	 */
	private static void onLootShare(String owner) {
		Customer c = customer(owner);
		if (c == null) return;
		long nowMs = System.currentTimeMillis();
		// 0. Schon über 0 Leben / Verschwinden gezählt: die Meldung bestätigt nur
		for (Tracked e : recentCounted) {
			if (!e.lootConfirmed && owner.equalsIgnoreCase(e.owner)) {
				e.lootConfirmed = true;
				debug("LOOT SHARE von " + owner + " bestätigt den schon gezählten Kill");
				return;
			}
		}
		Tracked t = null;
		// 1. Schild, das gerade verschwunden ist (zuletzt verschwundenes zuerst)
		long bestEnd = -1;
		for (Tracked e : ended) {
			if (e.owner != null && !e.owner.equalsIgnoreCase(owner)) continue;
			long end = endedAt.getOrDefault(e, 0L);
			if (nowMs - end < 10_000 && end > bestEnd) {
				bestEnd = end;
				t = e;
			}
		}
		// 2. Sonst ein noch sichtbares Schild mit 0 Leben bzw. das niedrigste Leben (Meldung kam vor dem Verschwinden)
		if (t == null) {
			long bestHp = Long.MAX_VALUE;
			for (Tracked x : tracked.values()) {
				if (x.counted) continue;
				if (x.owner != null && !x.owner.equalsIgnoreCase(owner)) continue;
				long hp = x.curHp < 0 ? Long.MAX_VALUE - 1 : x.curHp;
				if (hp < bestHp) {
					bestHp = hp;
					t = x;
				}
			}
		}
		if (t != null) {
			t.owner = owner;
			debug("LOOT SHARE → Boss-Schild " + t.type + " (" + t.maxHp + " HP max, " + t.curHp + " HP zuletzt)");
		}
		if (t != null) {
			ended.remove(t);
			Long end = endedAt.remove(t);
			t.endAt = end != null ? end : System.currentTimeMillis();
		} else {
			// Schild nicht gefunden: trotzdem zählen, nur ohne Kill-Zeit und Tier
			t = new Tracked();
			t.owner = owner;
			t.firstSeen = 0;
			t.endAt = System.currentTimeMillis();
			debug("LOOT SHARE von " + owner + " ohne gefundenes Boss-Schild");
		}
		t.lootConfirmed = true;
		count(t, "LOOT SHARE");
	}

	private static void onCustomerBossKilled(Tracked t) {
		Customer c = customer(t.owner);
		if (c == null) return;
		long now = System.currentTimeMillis();
		double seconds = t.firstSeen > 0 ? (t.endAt - t.firstSeen) / 1000.0 : -1;
		int tier = t.tier5Name ? 5 : t.type != null ? tierFromHp(t.type, t.maxHp) : 0;
		debug("Boss von " + c.name + " tot: " + t.type + " Tier " + tier + " (" + t.maxHp + " HP), " + seconds + " s");

		// Passenden offenen Auftrag finden
		Order match = null;
		Order sameType = null;
		for (Order o : c.orders) {
			if (o.finished()) continue;
			boolean typeOk = t.type == null || o.category.startsWith(t.type);
			if (!typeOk) continue;
			if (sameType == null) sameType = o;
			if (tier > 0 && o.category.equals(t.type + " " + SlayerLevels.roman(tier))) match = o;
		}
		if (match == null && tier == 0) match = sameType; // Tier nicht erkannt: zum offenen Auftrag dieses Slayers zählen

		if (match == null) {
			if (sameType != null && tier > 0) {
				// Falsches Tier gespawnt
				c.wrongTier++;
				save();
				if (SlayerConfig.get(SlayerOptions.CARRY_WRONG_TIER)) {
					String spawned = t.type + " " + SlayerLevels.roman(tier);
					SlayerTracker.chat(Component.literal(Lang.t("Falsches Tier: ", "Wrong tier: ")).withStyle(ChatFormatting.RED, ChatFormatting.BOLD)
							.append(Component.literal(Lang.t(c.name + " hat " + spawned + " gespawnt, bestellt ist " + sameType.category + ". Zählt nicht.",
									c.name + " spawned " + spawned + ", ordered is " + sameType.category + ". Not counted."))
									.withStyle(s -> s.withBold(false).withColor(ChatFormatting.YELLOW))));
					AlertHud.showImportant(Lang.t("Falsches Tier!", "Wrong tier!"), c.name + ": " + spawned, SlayerOptions.alertColor(SlayerOptions.CARRY_WRONG_TIER_COLOR, AlertHud.COLOR_SPAWN));
				}
			}
			return;
		}

		match.done++;
		if (seconds > 0 && seconds < 290) {
			c.killTimes.add(Math.round(seconds * 100) / 100.0);
			while (c.killTimes.size() > 50) c.killTimes.removeFirst();
		}
		if (c.lastBossAt > 0) {
			long gap = now - c.lastBossAt;
			if (gap < ACTIVE_GAP) {
				c.intervals.add(gap / 1000.0);
				while (c.intervals.size() > 50) c.intervals.removeFirst();
				data.carryMillis.merge(LocalDate.now().toString(), gap, Long::sum);
			}
		}
		c.lastBossAt = now;
		save();

		if (match.finished() && SlayerConfig.get(SlayerOptions.CARRY_DONE_ALERT)) {
			SlayerTracker.chat(Component.literal(Lang.t("Carry fertig: ", "Carry done: ")).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
					.append(Component.literal(c.name + " · " + match.requested + "x " + match.category
							+ (c.open() > 0 ? Lang.t(" · noch offen: ", " · still open: ") + Format.fixedShort(c.open()) : Lang.t(" · bezahlt", " · paid")))
							.withStyle(s -> s.withBold(false).withColor(ChatFormatting.WHITE))));
			AlertHud.showImportant(Lang.t("Carry fertig!", "Carry done!"), c.name + " · " + match.requested + "x " + match.category, SlayerOptions.alertColor(SlayerOptions.CARRY_DONE_COLOR, AlertHud.COLOR_KILL));
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2f));
		}
		checkPayment(c);
	}

	/** Zahlungs-Wächter: mehr Bosse erledigt als bezahlt? */
	private static void checkPayment(Customer c) {
		if (!SlayerConfig.get(SlayerOptions.CARRY_PAY_WARNING)) return;
		long unpaid = c.doneValue() - c.paid;
		if (unpaid <= 0 || c.totalCost() <= 0) return;
		long avgPrice = Math.max(1, c.totalCost() / Math.max(1, c.requested()));
		long bosses = (long) Math.ceil(unpaid / (double) avgPrice);
		SlayerTracker.chat(Component.literal(Lang.t("Nicht bezahlt: ", "Not paid: ")).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
				.append(Component.literal(Lang.t(c.name + " hat " + bosses + (bosses == 1 ? " erledigten Boss" : " erledigte Bosse") + " nicht bezahlt (",
						c.name + " has not paid for " + bosses + (bosses == 1 ? " finished boss" : " finished bosses") + " (") + Format.fixedShort(unpaid) + ").")
						.withStyle(s -> s.withBold(false).withColor(ChatFormatting.YELLOW))));
		Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS, 0.8f));
	}

	// ------------------------------------------------------------------ Zahlungen über den Handel

	private static final Pattern TRADE_DONE = Pattern.compile("^Trade completed with (?:\\[[^]]+] )?(?<name>[A-Za-z0-9_]{1,16})!$");
	private static final Pattern TRADE_COINS = Pattern.compile("^\\+ (?<coins>[\\d.,]+[kKmMbB]?) coins$");
	private static String lastTrade = null;
	private static long lastTradeAt = 0;

	private static final Pattern LOOT_SHARE = Pattern.compile("^LOOT SHARE!? You received loot for assisting (?<name>[A-Za-z0-9_]{1,16})!?$");

	// Party-Meldungen von Hypixel (Ränge und SkyBlock-Level in [..] werden übersprungen)
	private static final String RANKED = "(?:\\[[^\\]]+]\\s*)*(\\w{1,16})";
	private static final Pattern P_JOINED = Pattern.compile("^" + RANKED + " joined the party\\.?$");
	private static final Pattern P_JOINED_OTHER = Pattern.compile("^You have joined " + RANKED + "'s? party!?$");
	private static final Pattern P_PARTYING_WITH = Pattern.compile("^You'll be partying with: (.+)$");
	private static final Pattern P_LEFT = Pattern.compile("^" + RANKED
			+ " (?:has left the party\\.?|has been removed from the party\\.?|was removed from your party because they disconnected\\.?)$");
	private static final Pattern P_KICKED_OFFLINE = Pattern.compile("^Kicked " + RANKED + " because they were offline\\.?$");
	private static final Pattern P_CLEAR = Pattern.compile("^(?:You left the party\\.?|The party was disbanded.*|.* has disbanded the party!?"
			+ "|You have been kicked from the party.*|You are not currently in a party\\.?|You are not in a party.*)$");
	private static final Pattern P_PARTY_CHAT = Pattern.compile("^Party > " + RANKED + ": .*$");
	private static final Pattern P_LIST_HEADER = Pattern.compile("^Party Members \\(\\d+\\)$");
	private static final Pattern P_LIST = Pattern.compile("^Party (?:Leader|Moderators|Members): (.+)$");

	/** Party-Mitglieder aus dem Chat mitlesen. */
	private static void onPartyChat(String line) {
		Matcher m;
		if ((m = P_JOINED.matcher(line)).matches() || (m = P_JOINED_OTHER.matcher(line)).matches() || (m = P_PARTY_CHAT.matcher(line)).matches()) {
			if (party.add(m.group(1))) debug("Party: " + m.group(1) + " dabei → " + party);
		} else if ((m = P_LEFT.matcher(line)).matches() || (m = P_KICKED_OFFLINE.matcher(line)).matches()) {
			if (party.remove(m.group(1))) debug("Party: " + m.group(1) + " weg → " + party);
		} else if (P_CLEAR.matcher(line).matches()) {
			if (!party.isEmpty()) debug("Party aufgelöst");
			party.clear();
		} else if (P_LIST_HEADER.matcher(line).matches()) {
			party.clear(); // gleich folgt die vollständige Liste (/party list)
		} else if ((m = P_PARTYING_WITH.matcher(line)).matches() || (m = P_LIST.matcher(line)).matches()) {
			for (String part : m.group(1).split("[,●]")) {
				String name = part.replaceAll("\\[[^\\]]+]", "").trim();
				if (PLAYER_NAME.matcher(name).matches()) party.add(name);
			}
			debug("Party-Liste → " + party);
		}
	}

	public static void onChat(String clean) {
		String line = clean.trim();
		onPartyChat(line);
		Matcher loot = LOOT_SHARE.matcher(line);
		if (loot.matches()) {
			debug("LOOT SHARE: " + loot.group("name"));
			onLootShare(loot.group("name"));
			return;
		}
		Matcher done = TRADE_DONE.matcher(line);
		if (done.matches()) {
			lastTrade = done.group("name");
			lastTradeAt = System.currentTimeMillis();
			debug("Handel mit " + lastTrade);
			return;
		}
		Matcher coins = TRADE_COINS.matcher(line);
		if (coins.matches() && lastTrade != null && System.currentTimeMillis() - lastTradeAt < 3000) {
			Customer c = customer(lastTrade);
			if (c == null) return;
			try {
				long amount = Math.round(PurseApi.parse(coins.group("coins")));
				addPayment(c, amount, true);
				String rest = c.open() > 0 ? Lang.t(" · noch offen: ", " · still open: ") + Format.fixedShort(c.open()) : Lang.t(" · alles bezahlt", " · fully paid");
				if (SlayerOptions.showChat(SlayerOptions.CARRY_PAYMENT_ALERT)) {
					SlayerTracker.chat(Component.literal(Lang.t("Zahlung erhalten: ", "Payment received: ")).withStyle(ChatFormatting.GREEN)
							.append(Component.literal(c.name + " +" + Format.fixedShort(amount) + rest).withStyle(ChatFormatting.WHITE)));
				}
				if (SlayerOptions.showPopup(SlayerOptions.CARRY_PAYMENT_ALERT)) {
					AlertHud.show(Lang.t("Zahlung erhalten!", "Payment received!"), c.name + " +" + Format.fixedShort(amount) + rest, SlayerOptions.alertColor(SlayerOptions.CARRY_PAYMENT_COLOR, AlertHud.COLOR_KILL));
				}
			} catch (NumberFormatException ignored) {}
		}
	}

	// ------------------------------------------------------------------ Party-Chat (nur auf Klick)

	public static void sendParty(String message) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.getConnection() == null) return;
		mc.getConnection().sendCommand("pc " + message);
	}

	public static String progressMessage(Customer c) {
		StringBuilder sb = new StringBuilder(c.name + " Carry: ");
		for (int i = 0; i < c.orders.size(); i++) {
			Order o = c.orders.get(i);
			if (i > 0) sb.append(", ");
			sb.append(o.done).append("/").append(o.requested).append(" ").append(shortCategory(o.category));
		}
		return sb.toString();
	}

	public static String openMessage(Customer c) {
		return c.name + " Carry: " + Lang.t("bezahlt ", "paid ") + Format.fixedShort(c.paid) + " / " + Format.fixedShort(c.totalCost())
				+ ", " + Lang.t("noch offen ", "still open ") + Format.fixedShort(Math.max(0, c.open()));
	}

	public static String doneMessage(Customer c) {
		return Lang.t("Carry für " + c.name + " fertig (" + c.done() + "/" + c.requested() + "). Danke!",
				"Carry for " + c.name + " done (" + c.done() + "/" + c.requested() + "). Thanks!");
	}

	/** "Revenant Horror V" → "Rev V". */
	public static String shortCategory(String category) {
		String tier = category.substring(category.lastIndexOf(' ') + 1);
		String t = category.startsWith("Revenant") ? "Rev" : category.startsWith("Tarantula") ? "Tara" : category.startsWith("Sven") ? "Sven"
				: category.startsWith("Voidgloom") ? "Eman" : category.startsWith("Inferno") ? "Blaze" : "Vamp";
		return t + " " + tier;
	}

	// ------------------------------------------------------------------ Speichern

	public static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader reader = Files.newBufferedReader(FILE)) {
			SaveFile loaded = GSON.fromJson(reader, SaveFile.class);
			if (loaded == null) return;
			if (loaded.customers == null) loaded.customers = new ArrayList<>();
			if (loaded.prices == null) loaded.prices = new LinkedHashMap<>();
			if (loaded.history == null) loaded.history = new ArrayList<>();
			if (loaded.payments == null) loaded.payments = new ArrayList<>();
			if (loaded.carryMillis == null) loaded.carryMillis = new TreeMap<>();
			for (Customer c : loaded.customers) {
				if (c.orders == null) c.orders = new ArrayList<>();
				if (c.killTimes == null) c.killTimes = new ArrayList<>();
				if (c.intervals == null) c.intervals = new ArrayList<>();
			}
			data = loaded;
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht lesen.", FILE, e);
		}
	}

	public static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(data, writer);
			}
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht speichern.", FILE, e);
		}
	}

	private static double avg(List<Double> list) {
		if (list.isEmpty()) return -1;
		double s = 0;
		for (double d : list) s += d;
		return s / list.size();
	}

	private static void debug(String message) {
		if (SlayerConfig.get(SlayerOptions.DEBUG)) HypixelSlayer.LOGGER.info("[Carry] {}", message);
	}
}
