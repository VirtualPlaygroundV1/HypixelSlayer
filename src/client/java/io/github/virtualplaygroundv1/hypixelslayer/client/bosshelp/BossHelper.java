package io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig.Option;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.Ui;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.AlertHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.PurseApi;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.Sidebar;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.TimeAnalysis;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Boss-Hilfen: erkennt deinen Slayer-Boss (und die deiner Party), wertet seine Phasen aus, warnt auf dem Bildschirm
 * und zeichnet Hitbox, Beacon, Eier usw. in die Welt (über Minecrafts Gizmo-System, ohne Eingriff in den Spielcode).
 *
 * Erkennung: Jeder Slayer-Boss hat ein Namensschild "[Lv377]  Atoned Horror 10M/10M❤" und ein Timer-Schild "02:57".
 * Besitzer ist der Spieler, neben dem der Boss mit fast vollem Timer auftaucht (wie beim Carry-Tracker).
 * Alle Phasen-Signale sind im Debug-Log sichtbar ("[Boss]"), damit sie im Spiel nachgemessen werden können.
 */
public final class BossHelper {
	private BossHelper() {}

	// ------------------------------------------------------------------ Daten

	public enum Type {
		REVENANT("Revenant Horror"), TARANTULA("Tarantula Broodfather"), SVEN("Sven Packmaster"),
		VOIDGLOOM("Voidgloom Seraph"), INFERNO("Inferno Demonlord"), VAMPIRE("Riftstalker Bloodfiend");

		public final String display;

		Type(String display) {
			this.display = display;
		}
	}

	/** Ein beobachteter Slayer-Boss. */
	private static final class Boss {
		int plateId;
		Type type;
		String plateName = "";
		long firstSeen;
		String owner;
		boolean ownerChecked;
		int mobId = -1;
		long curHp = -1, maxHp = -1;
		int timer = -1;
		boolean t5;
		/** Alle Schilder des Boss-Stapels (Name, Timer, Attunement …), mit " | " verbunden. */
		String stack = "";
		boolean relevant;
		/** Besitzer kam vom Schild "… SLAYER BOSS" (sicher). */
		boolean tagged;
		// Voidgloom
		boolean laser;
		long laserSince;
		long lastRiding;
		boolean wasRiding;
		/** Wie oft der Boss in der aktuellen Laser-Phase aufgestiegen ist (1 = Ansprung oder langer Ritt, 2+ = langer Ritt). */
		int ridesInPhase;
		/** Hitshield stand schon da (für "JETZT DPS!"/"JETZT MELEE!"); kam es während des Lasers, wird danach gemeldet. */
		boolean shieldShown, shieldDuringLaser;
		long rideStart;
		/** Wie lange der Boss zuletzt am Stück geritten ist (ms). */
		long lastRideMs;
		// Tarantula T5: sichtbare Spinnen, die zum Boss gehören (unten/oben, "Grumm"/"Dinnerbone")
		final Set<Integer> companions = new HashSet<>();
		boolean eggAlerted;
		// Revenant
		boolean boom;
		boolean enraged;
		/** Revenant: Timer-Schild "Mad 02:19" – kurz vor dem Enrage. */
		boolean mad;
		// Sven
		boolean protectedPhase;
		/** Bloodfrenzy-Stapel (Zahl vor dem Timer, z. B. "Protected (25%) 7 03:47"), -1 = unbekannt. */
		int frenzy = -1;
		/** Schadensresistenz durch Welpen in % ("Protected (50%)"), 0 = keine. */
		int protPct;
		// Sven T5: besetzter Alpha-Chief (Entity-ID des Wolfs, Name), verwundbar (Sekunden, -1 = nein)
		int possessedId = -1;
		String possessedName;
		long possessedSeen;
		long lastPossDebug;
		int lastPossessedId = -1;
		boolean killSincePoss;
		int vulnerable = -1;
		long vulnAnnounced;
		int hits = -1;
		int heads;
		// Tarantula
		int eggs;
		// Inferno
		String attunement;
		/** Attunement laut Schild gerade jetzt ("ASHEN ♨5 04:13") und Treffer bis zum nächsten Wechsel (♨-Zahl). */
		String liveAttunement;
		int attHits = -1;
		/** Dämon Quazii/Typhoeus (eigenes Schild mit eigenem Attunement, der Boss selbst ist in der Phase weg). */
		boolean demon;
		// Phasen, die pro Boss nur einmal gemeldet werden
		final Set<String> once = new HashSet<>();
		long lastDump;
	}

	private static final Map<Integer, Boss> bosses = new LinkedHashMap<>();
	/** Zusätzliche Ziele, die eingerahmt werden (Dämonen, Welpen, Spinnen): Entity-ID → Farbe. */
	private static final Map<Integer, Integer> extraTargets = new HashMap<>();
	/** Köpfe (Nukekubi): Entity-IDs. */
	private static final Set<Integer> heads = new HashSet<>();
	/** TNT: Entity-ID → Restzeit in Ticks (-1 = unbekannt). */
	private static final Map<Integer, Integer> tnt = new HashMap<>();
	/** Gelandete Beacons: Position → seit wann (ms). */
	private static final Map<BlockPos, Long> beacons = new HashMap<>();
	/** Geworfene Beacons (Rüstungsständer mit Beacon): Entity-IDs. */
	private static final Set<Integer> flyingBeacons = new HashSet<>();
	/** Eier: Entity-IDs und Block-Positionen. */
	private static final Set<Integer> eggEntities = new HashSet<>();
	private static final Set<BlockPos> eggBlocks = new HashSet<>();
	/** Feuersäulen: Entity-ID → Text ("7s 8 hits"). */
	private static final Map<Integer, String> pillars = new HashMap<>();
	/** Geworfene Beacons: Rüstungsständer-ID → Schild-ID des Voidgloom, der am nächsten war (= Werfer). */
	private static final Map<Integer, Integer> beaconThrower = new HashMap<>();
	/** Beacons des eigenen Bosses im Flug: letzte Position und wann zuletzt gesehen (dort landet der Beacon-Block). */
	private static final Map<Integer, Vec3> ownBeaconPos = new HashMap<>();
	private static final Map<Integer, Long> ownBeaconSeen = new HashMap<>();
	/** Gehaltener Dagger (für das Debug-Log seiner Beschreibung, einmal pro Item). */
	private static String loggedDagger = "";
	private static int pups = 0;
	/** Sven T5: Wolf, in dem der eigene Boss gerade steckt (-1 = keiner). */
	private static int possessedTarget = -1;
	/** Alle lebenden Chiefs deines eigenen Sven T5 (für "Andere Chiefs ausblenden"), jeden Tick neu. */
	private static final Set<Integer> ownT5Chiefs = new HashSet<>();

	/** Gemeldete Ereignisse mit Zeitpunkt (damit dieselbe Meldung nicht dauernd kommt). */
	private static final Map<String, Long> recentAlerts = new HashMap<>();

	private static int ticks = 0;
	private static final Pattern HP = Pattern.compile("([\\d.,]+[kKmMbB]?)(?:/([\\d.,]+[kKmMbB]?))?❤");
	private static final Pattern HITS = Pattern.compile("(\\d+) Hits?\\b");
	/** Timer am Zeilenende: "02:57", "Boom! 02:29", "Protected 03:53", "ASHEN ♨8 04:19". */
	private static final Pattern TIMER = Pattern.compile("(?:^|\\s)(\\d{1,2}):(\\d{2})$");
	/** Hypixel hängt an jeden Slayer-Boss "Steve's SLAYER BOSS" bzw. "Alex' SLAYER BOSS". */
	private static final Pattern OWNER_TAG = Pattern.compile("(\\w{1,16})'s? SLAYER BOSS");
	/** Attunement-Schild unter Boss bzw. Dämon: "ASHEN ♨8 04:19" (♨-Zahl = Treffer bis zum nächsten Wechsel). */
	private static final Pattern ATTUNE_LINE = Pattern.compile("^(ASHEN|SPIRIT|AURIC|CRYSTAL) ♨(\\d+)");
	private static final Pattern STRIKE = Pattern.compile("Strike using the (ASHEN|SPIRIT|AURIC|CRYSTAL) attunement");
	/**
	 * Laser-Phase (gemessen 2026-12-10, Voidgloom IV): der Boss steigt erst kurz auf (0,2–1,3 s), steigt ab und steigt
	 * 0,5–2,5 s später für ~6,5 s wieder auf. Kürzeres Reiten als LASER_HOP_MS gilt als dieser Ansprung; danach wird
	 * bis zu LASER_GAP_MS auf das lange Reiten gewartet. Nach dem langen Reiten ist die Phase sofort vorbei.
	 */
	private static final long LASER_HOP_MS = 3000;
	private static final long LASER_GAP_MS = 3500;
	/**
	 * Sven-Timer-Schild (0.28): "03:59", "13 03:49", "Protected (25%) 7 03:47", T5: "Vulnerable (5s) Protected (80%) 5 03:52".
	 * Gruppen: 1 = verwundbar (s), 2 = Resistenz %, 3 = Bloodfrenzy-Stapel. Vor der Stapel-Zahl steht ein Icon aus dem
	 * Hypixel-Ressourcenpaket (Privatbereich, gemessen U+E02F), das hier übersprungen wird.
	 */
	private static final Pattern SVEN_TIMER = Pattern.compile(
			"(?:^|\\| )(?:Vulnerable \\((\\d+)s\\) ?)?(?:Protected \\((\\d+)%\\) ?)?(?:[\\p{Co}\\p{So}]? ?(\\d{1,3}) )?\\d{1,2}:\\d{2}(?= \\||$)");
	/** Sven-Welpen bzw. T5-Alpha-Chiefs (0.28): "[Lv184]  ☠ Warrior Wolf 625k/625k❤". */
	private static final Pattern SVEN_CHIEF = Pattern.compile("(Warrior|Ranger|Howling|Explosive) Wolf");
	/** Revenant-Timer-Schild vor dem Enrage: "Mad 02:19" (eigene Zeile im Stapel). */
	private static final Pattern MAD = Pattern.compile("(?:^|\\| )Mad \\d{1,2}:\\d{2}(?= \\||$)");
	private static final Pattern PILLAR =Pattern.compile("(\\d+)s (\\d+) hits?");
	private static final String[] ATTUNEMENTS = {"ASHEN", "SPIRIT", "AURIC", "CRYSTAL"};
	private static final int FRESH_TIMER = 170;
	private static final int OWNER_RADIUS = 15;
	/** So lange (ms) hat man laut Hypixel Zeit, den Beacon zu zerstören. */
	private static final long BEACON_MS = 5_000;

	// Farben (ARGB)
	private static final int C_HITBOX = 0xFFFFFFFF;
	private static final int C_EXTRA = 0xFFFFB547;
	private static final int C_GOOD = 0xFF4ADE80;
	private static final int C_BAD = 0xFFFF4D5E;
	private static final int C_BEACON = 0xFFFF2E4D;
	private static final int C_EGG = 0xFFFF8A00;
	private static final int C_HEAD = 0xFFC77DFF;
	private static final int C_TNT = 0xFFFF4D5E;

	// ------------------------------------------------------------------ Tick

	public static void tick(Minecraft mc) {
		ticks++;
		if (mc.level == null || mc.player == null) {
			clear();
			return;
		}
		long now = System.currentTimeMillis();

		// Verschwundene Bosse entfernen, bekannte aktualisieren
		Iterator<Map.Entry<Integer, Boss>> it = bosses.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, Boss> e = it.next();
			Entity plate = mc.level.getEntity(e.getKey());
			if (plate == null || plate.isRemoved()) {
				Boss b = e.getValue();
				if (b.relevant) debug(b.type.display + " von " + b.owner + " verschwunden");
				it.remove();
				continue;
			}
			update(mc, plate, e.getValue(), now);
		}

		// Neue Boss-Schilder suchen (alle 4 Ticks reicht)
		if (ticks % 4 == 0) {
			for (Entity entity : mc.level.entitiesForRendering()) {
				if (bosses.containsKey(entity.getId()) || entity.distanceToSqr(mc.player) > 48 * 48) continue;
				String text = text(entity);
				Type type = typeOf(text);
				if (type == null || !(text.contains("❤") || HITS.matcher(text).find())) continue;
				Boss b = new Boss();
				b.plateId = entity.getId();
				b.type = type;
				b.firstSeen = now;
				bosses.put(entity.getId(), b);
				update(mc, entity, b, now);
				debug("Boss-Schild: '" + text + "' (Timer " + b.timer + " s)");
			}
		}
		assignOwnBossFallback(mc);

		// Mechaniken der relevanten Bosse
		extraTargets.clear();
		heads.clear();
		tnt.clear();
		flyingBeacons.clear();
		eggEntities.clear();
		pillars.clear();
		pups = 0;
		possessedTarget = -1;
		ownT5Chiefs.clear();
		boolean anyEman = false, anyTara = false;
		for (Boss b : bosses.values()) {
			if (!b.relevant) continue;
			Entity mob = b.mobId >= 0 ? mc.level.getEntity(b.mobId) : null;
			Entity plate = mc.level.getEntity(b.plateId);
			Entity center = mob != null ? mob : plate;
			if (center == null) continue;
			switch (b.type) {
				case VOIDGLOOM -> {
					anyEman = true;
					voidgloom(mc, b, mob, center, now);
				}
				case INFERNO -> inferno(mc, b, center);
				case REVENANT -> revenant(mc, b, center);
				case SVEN -> sven(mc, b, center);
				case TARANTULA -> {
					anyTara = true;
					tarantula(mc, b, mob, center);
				}
				case VAMPIRE -> vampire(b);
			}
			if (SlayerConfig.get(SlayerOptions.DEBUG) && now - b.lastDump > 2000) {
				b.lastDump = now;
				dump(mc, b, center);
			}
		}
		if (!anyEman) {
			beacons.clear();
			beaconThrower.clear();
			ownBeaconPos.clear();
			ownBeaconSeen.clear();
		}
		ownBeaconSeen.entrySet().removeIf(e -> {
			boolean old = now - e.getValue() > 15_000;
			if (old) ownBeaconPos.remove(e.getKey());
			return old;
		});
		if (beaconThrower.size() > 200) beaconThrower.clear();
		if (!anyTara) eggBlocks.clear();
		if (SlayerConfig.get(SlayerOptions.DEBUG)) logDagger(mc);
		recentAlerts.values().removeIf(t -> now - t > 60_000);
	}

	private static void clear() {
		bosses.clear();
		extraTargets.clear();
		heads.clear();
		tnt.clear();
		beacons.clear();
		flyingBeacons.clear();
		eggEntities.clear();
		eggBlocks.clear();
		pillars.clear();
		beaconThrower.clear();
		ownBeaconPos.clear();
		ownBeaconSeen.clear();
	}

	/** Schild, Stapel, Leben, Timer, Besitzer und das Mob-Entity eines Bosses aktualisieren. */
	private static void update(Minecraft mc, Entity plate, Boss b, long now) {
		b.plateName = text(plate);
		if (b.plateName.contains("Atoned Horror") || b.plateName.contains("Conjoined Brood") || b.plateName.contains("Packmaster Soul")) b.t5 = true;
		String upName = b.plateName.toUpperCase(Locale.ROOT);
		b.demon = upName.contains("QUAZII") || upName.contains("TYPHOEUS");

		// Stapel: alle Schilder direkt über/unter dem Namensschild. Timer und Besitzer-Schild jeweils vom nächstgelegenen.
		AABB box = new AABB(plate.getX() - 0.8, plate.getY() - 4, plate.getZ() - 0.8, plate.getX() + 0.8, plate.getY() + 1.5, plate.getZ() + 0.8);
		StringBuilder sb = new StringBuilder(b.plateName);
		b.timer = -1;
		double timerDist = Double.MAX_VALUE, tagDist = Double.MAX_VALUE, attDist = Double.MAX_VALUE;
		String tagOwner = null;
		b.liveAttunement = null;
		b.attHits = -1;
		for (Entity e : mc.level.getEntities(plate, box)) {
			String t = text(e).trim();
			if (t.isEmpty()) continue;
			sb.append(" | ").append(t);
			double d = horizontalDistSqr(e, plate);
			// Inferno: Attunement-Schild ("SPIRIT ♨6 04:09") – jedes Mal neu, es wechselt alle paar Treffer
			Matcher am = ATTUNE_LINE.matcher(t);
			if (am.find() && d < attDist) {
				attDist = d;
				b.liveAttunement = am.group(1);
				b.attHits = Integer.parseInt(am.group(2));
			}
			Matcher m = TIMER.matcher(t);
			if (m.find() && d < timerDist) {
				timerDist = d;
				b.timer = Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2));
			}
			Matcher tag = OWNER_TAG.matcher(t);
			if (tag.find() && d < tagDist) {
				tagDist = d;
				tagOwner = tag.group(1);
			}
		}
		b.stack = sb.toString();
		if (tagOwner != null && !tagOwner.equalsIgnoreCase(b.owner)) {
			b.owner = tagOwner;
			b.tagged = true;
			b.ownerChecked = true;
			debug("Boss " + b.type.display + " gehört " + b.owner + " (Schild \"SLAYER BOSS\")");
		}

		Matcher hp = HP.matcher(b.plateName);
		if (hp.find()) {
			try {
				b.curHp = Math.round(PurseApi.parse(hp.group(1)));
				long max = hp.group(2) != null ? Math.round(PurseApi.parse(hp.group(2))) : b.curHp;
				if (max > b.maxHp) b.maxHp = max;
			} catch (NumberFormatException ignored) {}
		}
		Matcher hits = HITS.matcher(b.stack);
		b.hits = hits.find() ? Integer.parseInt(hits.group(1)) : -1;

		if (!b.ownerChecked) checkOwner(mc, plate, b, now);
		b.relevant = relevant(mc, b);

		// Mob unter dem Schild (neu suchen, wenn weg oder zu weit vom Schild entfernt).
		// Voidgloom: beim Laser reitet er einen Rüstungsständer und steht dabei weiter vom Schild weg – dann nicht
		// neu suchen (sonst wurde ein Laser-Guardian zum "Boss" und die Laser-Phase brach ab).
		Entity mob = b.mobId >= 0 ? mc.level.getEntity(b.mobId) : null;
		boolean alive = mob != null && !mob.isRemoved();
		double keepDist = b.type == Type.VOIDGLOOM ? 8 * 8 : 4;
		boolean keep = alive && (b.type == Type.VOIDGLOOM ? mob.distanceToSqr(plate) : horizontalDistSqr(mob, plate)) <= keepDist;
		if (!keep) {
			Entity found = findMob(mc, plate, b.type, b.demon);
			if (found != null && (mob == null || found.getId() != mob.getId())) {
				if (mob != null) debug(b.type.display + ": Mob gewechselt " + mob.getClass().getSimpleName() + " → " + found.getClass().getSimpleName());
			}
			b.mobId = found != null ? found.getId() : -1;
		}
	}

	private static void checkOwner(Minecraft mc, Entity plate, Boss b, long now) {
		if (b.timer < 0) {
			if (now - b.firstSeen > 2000) b.ownerChecked = true;
			return;
		}
		b.ownerChecked = true;
		if (b.timer < FRESH_TIMER) return;
		Player nearest = null;
		double best = Double.MAX_VALUE;
		for (Player p : mc.level.players()) {
			if (p.getUUID().version() != 4) continue;
			double d = horizontalDistSqr(p, plate);
			if (d < best) {
				best = d;
				nearest = p;
			}
		}
		if (nearest != null && best <= OWNER_RADIUS * OWNER_RADIUS) {
			b.owner = nearest.getName().getString();
			debug("Boss " + b.type.display + " gehört " + b.owner + " (" + Math.round(Math.sqrt(best)) + " m)");
		}
	}

	/** Eigener Boss läuft laut Seitenleiste, aber der Spawn wurde verpasst: nächsten passenden Boss übernehmen. */
	private static void assignOwnBossFallback(Minecraft mc) {
		if (!SlayerTracker.bossAlive() || SlayerTracker.bossName() == null) return;
		String me = mc.player.getName().getString();
		Boss best = null;
		double bestD = 15 * 15;
		for (Boss b : bosses.values()) {
			if (me.equalsIgnoreCase(b.owner)) return;
			if (b.tagged || b.owner != null || !SlayerTracker.bossName().startsWith(b.type.display)) continue;
			Entity plate = mc.level.getEntity(b.plateId);
			if (plate == null) continue;
			double d = plate.distanceToSqr(mc.player);
			if (d < bestD) {
				bestD = d;
				best = b;
			}
		}
		if (best != null) {
			best.owner = me;
			best.relevant = true;
			debug("Eigener Boss nachträglich zugeordnet: " + best.type.display);
		}
	}

	private static boolean relevant(Minecraft mc, Boss b) {
		if (b.owner == null) return false;
		if (b.owner.equalsIgnoreCase(mc.player.getName().getString())) return true;
		if (!SlayerConfig.get(SlayerOptions.BH_PARTY)) return false;
		return CarryManager.inParty(b.owner) || CarryManager.customer(b.owner) != null;
	}

	private static boolean isOwn(Boss b) {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && b.owner != null && b.owner.equalsIgnoreCase(mc.player.getName().getString());
	}

	/** Das Mob-Entity direkt unter dem Namensschild (bevorzugt die passende Mob-Art). */
	private static Entity findMob(Minecraft mc, Entity plate, Type type, boolean demon) {
		AABB box = new AABB(plate.getX() - 1.5, plate.getY() - 4.5, plate.getZ() - 1.5, plate.getX() + 1.5, plate.getY() + 0.5, plate.getZ() + 1.5);
		Entity best = null;
		double bestScore = Double.MAX_VALUE;
		// Sven T5: Boss (lila Halsband) und besetzter Chief (rotes Halsband) stehen exakt übereinander
		String plateText = type == Type.SVEN ? text(plate) : "";
		boolean wantBoss = plateText.contains("Packmaster Soul"), wantChief = SVEN_CHIEF.matcher(plateText).find();
		for (Entity e : mc.level.getEntities(plate, box)) {
			if (!(e instanceof LivingEntity) || e instanceof ArmorStand || e == mc.player) continue;
			if (e instanceof Player p && p.getUUID().version() == 4) continue; // echte Spieler, keine NPC-Bosse
			// Nur die passende Mob-Art (früher reichte notfalls jede – so wurde beim Voidgloom ein Guardian zum Boss)
			if (!matchesType(e, type, demon)) continue;
			double score = horizontalDistSqr(e, plate);
			if (e instanceof Wolf w) {
				boolean purple = w.getCollarColor() == net.minecraft.world.item.DyeColor.PURPLE;
				if (wantBoss && !purple || wantChief && purple) score += 50;
			}
			if (score < bestScore) {
				bestScore = score;
				best = e;
			}
		}
		return best;
	}

	private static boolean matchesType(Entity e, Type type, boolean demon) {
		// Inferno-Dämonen sind Wither-Skelette (gemessen: "WitherSkeleton Kopf=player_head Hand=diamond_axe")
		if (demon) return !(e instanceof Blaze);
		return switch (type) {
			case REVENANT -> e instanceof Zombie;
			case TARANTULA -> e instanceof Spider;
			case SVEN -> e instanceof Wolf;
			case VOIDGLOOM -> e instanceof EnderMan;
			case INFERNO -> e instanceof Blaze;
			case VAMPIRE -> e instanceof Player;
		};
	}

	// ------------------------------------------------------------------ Voidgloom Seraph

	private static void voidgloom(Minecraft mc, Boss b, Entity mob, Entity center, long now) {
		// Laser-Phase: der Boss sitzt auf einem Rüstungsständer und ist unverwundbar (Ablauf siehe LASER_HOP_MS).
		boolean riding = mob != null && mob.isPassenger();
		if (riding && !b.wasRiding) {
			b.rideStart = now;
			b.ridesInPhase = b.laser ? b.ridesInPhase + 1 : 1;
			debug("Laser: Boss steigt auf" + (b.laser ? " (" + (now - b.lastRiding) / 1000.0 + " s nach dem Absteigen)" : ""));
		} else if (!riding && b.wasRiding) {
			b.lastRiding = now;
			b.lastRideMs = now - b.rideStart;
			debug("Laser: Boss steigt ab nach " + b.lastRideMs / 1000.0 + " s Reiten");
			// Lange Ritte merken: bei Server-Lag dauern sie länger (gemessen 6,2–6,6 s normal, bis 9,5 s bei Lag)
			if (b.lastRideMs >= LASER_HOP_MS && b.lastRideMs < 15_000) {
				// Ohne Ansprung reitet er am Stück (gemessen 8,3 s) – das enthält die sonst übliche Ansprung-Pause
				long ride = b.ridesInPhase >= 2 ? b.lastRideMs : Math.max(LASER_HOP_MS, b.lastRideMs - LASER_HOP_GAP_MS);
				recentLongRides.add(ride);
				if (recentLongRides.size() > 5) recentLongRides.remove(0);
			}
		}
		b.wasRiding = riding;
		boolean laser = riding || (b.laser && b.lastRideMs < LASER_HOP_MS && now - b.lastRiding < LASER_GAP_MS);
		if (laser && !b.laser) {
			b.laserSince = now;
			debug("Laser-Phase beginnt (Fahrzeug: " + mob.getVehicle().getClass().getSimpleName() + ")");
			// Schlüssel pro Phase: der Boss hat mehrere Laser-Phasen pro Kampf (früher kam nur die erste)
			if (on(SlayerOptions.EMAN_LASER)) alert("laser" + b.plateId + "_" + now, Lang.t("LASER-PHASE", "LASER PHASE"),
					Lang.t("Boss unverwundbar – ausweichen", "Boss invulnerable – dodge"), SlayerOptions.alertColor(SlayerOptions.EMAN_LASER_COLOR, 0xC77DFF), true);
		} else if (!laser && b.laser) {
			debug("Laser-Phase vorbei nach " + (now - b.laserSince) / 1000.0 + " s (erwarteter langer Ritt " + expectedLongRide() / 1000.0 + " s)");
			if (on(SlayerOptions.EMAN_LASER) && b.curHp != 0) alert("laserend" + b.plateId + "_" + now, Lang.t("LASER VORBEI!", "LASER OVER!"),
					Lang.t("Jetzt wieder Schaden machen", "Deal damage again"), SlayerOptions.alertColor(SlayerOptions.EMAN_LASER_COLOR, 0x4ADE80), false);
		}
		b.laser = laser;

		if (b.hits > 0 && b.once.add("hitson")) debug("Hitshield beginnt: " + b.hits + " Treffer");
		if (b.hits <= 0 && b.once.remove("hitson")) debug("Hitshield gebrochen");

		// Phasen-Hinweis: neues Schild → "Schild zerstören", Schild weg → "Nahkampf / DPS" (während des Lasers erst danach)
		boolean shield = b.hits > 0;
		if (on(SlayerOptions.EMAN_WEAPON) && b.curHp != 0) {
			if (!shield && b.shieldShown) {
				debug("Anzeige: Nahkampf / DPS");
				alert("dps" + b.plateId + "_" + now, Lang.t("NAHKAMPF / DPS!", "MELEE / DPS!"), Lang.t("Schild ist weg", "Shield is down"), SlayerOptions.alertColor(SlayerOptions.EMAN_WEAPON_COLOR, 0x4ADE80), false);
			} else if (shield && !b.laser && (!b.shieldShown || b.shieldDuringLaser)) {
				debug("Anzeige: Schild zerstören (" + b.hits + " Hits)");
				alert("melee" + b.plateId + "_" + now, Lang.t("SCHILD ZERSTÖREN!", "SHIELD BREAK!"), b.hits + " Hits", SlayerOptions.alertColor(SlayerOptions.EMAN_WEAPON_COLOR, 0xE879F9), false);
			}
		}
		b.shieldDuringLaser = shield && b.laser;
		b.shieldShown = shield;

		// Köpfe (Nukekubi): Rüstungsständer mit Spielerkopf ohne Namen. Laut Hypixel erst ab 33 % Leben – vorher (und
		// nach dem Tod) sind es die Köpfe fremder Bosse in der Nähe.
		boolean headPhase = b.maxHp > 0 && b.curHp > 0 && b.curHp <= b.maxHp * 0.36;
		AABB area = center.getBoundingBox().inflate(16, 8, 16);
		int count = 0;
		for (Entity e : mc.level.getEntities(center, area)) {
			if (!(e instanceof ArmorStand stand)) continue;
			ItemStack head = stand.getItemBySlot(EquipmentSlot.HEAD);
			if (head.is(Items.BEACON) || stand.getMainHandItem().is(Items.BEACON)) {
				// Werfer = der Voidgloom, der beim ersten Sehen am nächsten war. Beacons fremder Bosse ignorieren.
				Integer thrower = beaconThrower.get(e.getId());
				if (thrower == null) {
					Boss nearest = nearestBoss(mc, e, Type.VOIDGLOOM);
					thrower = nearest != null ? nearest.plateId : -1;
					beaconThrower.put(e.getId(), thrower);
					debug("Beacon geworfen von " + (nearest != null ? nearest.owner : "?") + (thrower == b.plateId ? " (eigener Boss)" : " – ignoriert"));
				}
				if (thrower != b.plateId) continue;
				flyingBeacons.add(e.getId());
				ownBeaconPos.put(e.getId(), e.position());
				ownBeaconSeen.put(e.getId(), now);
				if (on(SlayerOptions.EMAN_BEACON)) alert("beaconthrow" + e.getId(), "BEACON!", Lang.t("Beacon fliegt – gleich zerstören", "Beacon incoming – break it"), SlayerOptions.alertColor(SlayerOptions.EMAN_BEACON_COLOR, 0xFF2E4D), true);
				continue;
			}
			if (headPhase && head.is(Items.PLAYER_HEAD) && Sidebar.entityText(e).isEmpty()) {
				heads.add(e.getId());
				count++;
			}
		}
		if (count > b.heads && on(SlayerOptions.EMAN_HEADS)) {
			alert("heads" + b.plateId + "_" + count, Lang.t("KÖPFE!", "SKULLS!"), count + Lang.t(" Köpfe wegschlagen", " heads to hit"), SlayerOptions.alertColor(SlayerOptions.EMAN_HEADS_COLOR, 0xC77DFF), true);
		}
		b.heads = count;

		// Gelandete Beacons (echte Blöcke) rund um den Boss
		if (ticks % 2 == 0) {
			BlockPos c = center.blockPosition();
			Set<BlockPos> found = new HashSet<>();
			BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
			for (int dx = -14; dx <= 14; dx++) {
				for (int dz = -14; dz <= 14; dz++) {
					for (int dy = -5; dy <= 7; dy++) {
						p.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
						if (mc.level.getBlockState(p).is(Blocks.BEACON)) found.add(p.immutable());
					}
				}
			}
			beacons.keySet().retainAll(found);
			for (BlockPos pos : found) {
				// Nur Beacons, die dort landen, wo zuletzt ein Beacon deines Bosses flog (fremde Beacons ignorieren)
				if (!beacons.containsKey(pos) && !nearOwnBeacon(pos)) continue;
				if (beacons.putIfAbsent(pos, now) == null) {
					debug("Beacon-Block bei " + pos.toShortString());
					if (on(SlayerOptions.EMAN_BEACON)) alert("beacon" + pos.asLong(), "BEACON!", Lang.t("Sofort zerstören!", "Break it now!"), SlayerOptions.alertColor(SlayerOptions.EMAN_BEACON_COLOR, 0xFF2E4D), true);
				}
			}
		}
	}

	/**
	 * Gemessen 2026-12-10: Ansprung + Pause ≈ 1,9 s, langer Ritt 6,2–6,6 s (zusammen 8,2–8,7 s). Bei Server-Lag dauert der
	 * lange Ritt länger (7–9,5 s), deshalb zählt die Restzeit mit dem Median der letzten 5 langen Ritte dieser Sitzung.
	 */
	private static final long LASER_HOP_GAP_MS = 1900;
	private static final long LASER_LONG_DEFAULT_MS = 6500;
	private static final List<Long> recentLongRides = new ArrayList<>();

	private static long expectedLongRide() {
		if (recentLongRides.isEmpty()) return LASER_LONG_DEFAULT_MS;
		List<Long> s = new ArrayList<>(recentLongRides);
		s.sort(null);
		return s.get(s.size() / 2);
	}

	/**
	 * Geschätzte Restzeit der Laser-Phase in Sekunden, -1 = "gleich vorbei" (Schätzung abgelaufen, Boss reitet noch).
	 * Im langen Ritt (zweites Aufsteigen oder schon länger als ein Ansprung) zählt sie ab dessen Beginn, sonst ab dem
	 * ersten Aufsteigen inklusive der üblichen Ansprung-Pause.
	 */
	private static double laserLeft(Boss b, long now) {
		long longRide = expectedLongRide();
		boolean inLong = b.wasRiding && (b.ridesInPhase >= 2 || now - b.rideStart > 1600);
		long left = inLong ? longRide - (now - b.rideStart) : LASER_HOP_GAP_MS + longRide - (now - b.laserSince);
		if (!inLong) left = Math.max(left, longRide);
		return left <= 0 ? -1 : left / 1000.0;
	}

	private static String laserLeftText(Boss b, long now, String fmt) {
		double left = laserLeft(b, now);
		return left < 0 ? Lang.t("gleich vorbei", "ending") : Lang.t("noch ", "") + String.format(Format.locale(), fmt, left);
	}

	/** Nächster bekannte Boss dieser Art (auch fremde) zu einem Entity, gemessen am Mob, sonst am Schild. */
	private static Boss nearestBoss(Minecraft mc, Entity e, Type type) {
		Boss best = null;
		double bestD = Double.MAX_VALUE;
		for (Boss o : bosses.values()) {
			if (o.type != type || o.demon) continue;
			Entity at = o.mobId >= 0 ? mc.level.getEntity(o.mobId) : null;
			if (at == null) at = mc.level.getEntity(o.plateId);
			if (at == null) continue;
			double d = at.distanceToSqr(e);
			if (d < bestD) {
				bestD = d;
				best = o;
			}
		}
		return best;
	}

	/** Liegt dieser Beacon-Block dort, wo in den letzten 8 s ein Beacon deines Bosses geflogen ist? */
	private static boolean nearOwnBeacon(BlockPos pos) {
		long now = System.currentTimeMillis();
		Vec3 c = Vec3.atCenterOf(pos);
		for (Map.Entry<Integer, Vec3> e : ownBeaconPos.entrySet()) {
			Long seen = ownBeaconSeen.get(e.getKey());
			if (seen == null || now - seen > 8_000) continue;
			Vec3 p = e.getValue();
			double dx = p.x - c.x, dz = p.z - c.z;
			if (dx * dx + dz * dz <= 6 * 6 && Math.abs(p.y - c.y) <= 8) return true;
		}
		return false;
	}

	// ------------------------------------------------------------------ Inferno Demonlord

	/**
	 * Boss und Dämonen (Quazii, Typhoeus) tragen ein Attunement-Schild "ASHEN ♨8 04:19": die ♨-Zahl sind die Treffer bis
	 * zum nächsten Wechsel. In der Dämonen-Phase ist der Boss selbst weg – die Dämonen sind eigene Einträge mit eigenem
	 * "… SLAYER BOSS"-Schild (gemessen 2026-12-10, Inferno IV).
	 */
	private static void inferno(Minecraft mc, Boss b, Entity center) {
		boolean dead = b.maxHp > 0 && b.curHp == 0;
		if (b.liveAttunement != null && !dead) setAttunement(b, b.liveAttunement, "Schild");
		if (b.demon) {
			if (!dead && b.once.add("demon")) {
				debug("Dämon " + demonName(b) + " von " + b.owner + " (Mob " + (b.mobId >= 0 && mc.level.getEntity(b.mobId) != null
						? mc.level.getEntity(b.mobId).getClass().getSimpleName() : "nicht gefunden") + ", Attunement " + b.liveAttunement + ")");
				if (on(SlayerOptions.BLAZE_DEMONS)) {
					alert("demon" + b.plateId, Lang.t("DÄMON: ", "DEMON: ") + demonName(b).toUpperCase(Locale.ROOT),
							b.liveAttunement != null ? daggerHint(mc, b.liveAttunement) : Lang.t("IMMUN", "IMMUNE"), SlayerOptions.alertColor(SlayerOptions.BLAZE_DEMONS_COLOR, 0xFF4D5E), true);
				}
			}
			return;
		}

		AABB area = center.getBoundingBox().inflate(25, 10, 25);
		for (Entity e : mc.level.getEntities(center, area)) {
			String t = text(e);
			if (t.isEmpty()) continue;
			Matcher m = PILLAR.matcher(t);
			if (m.find()) {
				// Hypixel-Schild "7s 8 hits" sauber als "7 s · 8 Hits"
				String pillar = m.group(1) + " s · " + m.group(2) + Lang.t(" Hits", " hits");
				pillars.put(e.getId(), pillar);
				if (on(SlayerOptions.BLAZE_PILLAR)) alert("pillar" + e.getId(), Lang.t("FEUERSÄULE!", "FIRE PILLAR!"), pillar, SlayerOptions.alertColor(SlayerOptions.BLAZE_PILLAR_COLOR, 0xFF8A00), true);
			}
		}
	}

	private static String demonName(Boss b) {
		return b.plateName.toUpperCase(Locale.ROOT).contains("QUAZII") ? "Quazii" : "Typhoeus";
	}

	/** Lebende eigene Dämonen (für Anzeige und HUD). */
	private static List<Boss> ownDemons() {
		List<Boss> out = new ArrayList<>();
		for (Boss o : bosses.values()) {
			if (o.demon && o.relevant && isOwn(o) && o.curHp != 0) out.add(o);
		}
		return out;
	}

	private static void setAttunement(Boss b, String att, String source) {
		if (att.equals(b.attunement)) return;
		debug("Attunement: " + (b.demon ? demonName(b) + " " : "") + att + " (" + source + (b.attHits >= 0 ? ", " + b.attHits + " Hits" : "") + ")");
		b.attunement = att;
		if (!on(SlayerOptions.BLAZE_DAGGER)) return;
		String who = b.demon ? demonName(b).toUpperCase(Locale.ROOT) + " · " : "";
		alertAlways(who + att, daggerHint(Minecraft.getInstance(), att), SlayerOptions.alertColor(SlayerOptions.BLAZE_DAGGER_COLOR, attColor(att)));
	}

	/** Untertitel der Attunement-Meldung: "Pyrochaos Dagger · Modus Ashen" (dein Dagger aus dem Inventar). */
	private static String daggerHint(Minecraft mc, String att) {
		String d = mc.player != null ? daggerText(mc, att).replace(Lang.t(" (Modus wechseln)", " (switch mode)"), "") : dagger(att);
		return d + " · " + Lang.t("Modus ", "mode ") + cap(att);
	}

	/**
	 * Zeile unter dem Fadenkreuz: "SPIRIT · Deathripper Dagger · 4 Hits" (Dämonen mit Namen davor, "IMMUN" wenn man ihn
	 * gerade nicht treffen kann).
	 */
	private static void attunementLine(Minecraft mc, Boss b, List<String> texts, List<Integer> colors) {
		String who = b.demon ? demonName(b).toUpperCase(Locale.ROOT) + ": " : "";
		String att = b.liveAttunement != null ? b.liveAttunement : b.attunement;
		if (b.liveAttunement == null && b.stack.contains("IMMUNE")) {
			texts.add(who + Lang.t("IMMUN", "IMMUNE"));
			colors.add(0xFF9AA4B2);
			return;
		}
		if (att == null) return;
		StringBuilder line = new StringBuilder(who).append(att).append(" · ").append(daggerText(mc, att));
		if (b.attHits >= 0) line.append(" · ").append(b.attHits).append(" Hits");
		texts.add(line.toString());
		colors.add(0xFF000000 | attColor(att));
	}

	/**
	 * Passender Dagger aus deinem Inventar, z. B. "Deathripper Dagger" – mit Hinweis, wenn er im falschen Modus steht
	 * (Beschreibung "Attuned: Crystal", gemessen 2026-12-10). Ohne Dagger im Inventar: die Namen der passenden Reihe.
	 */
	private static String daggerText(Minecraft mc, String att) {
		boolean needFire = att.equals("ASHEN") || att.equals("AURIC");
		var inv = mc.player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (s.isEmpty()) continue;
			String name = s.getHoverName().getString();
			boolean fire = name.contains("Firedust") || name.contains("Burstfire") || name.contains("Heartfire") || name.contains("Pyrochaos");
			boolean kindle = name.contains("Kindlebane") || name.contains("Mawdredge") || name.contains("Twilight") || name.contains("Deathripper");
			if (needFire ? !fire : !kindle) continue;
			// Reforge (z. B. "Fabled") weglassen: nur "<Name> Dagger"
			String[] words = name.trim().split("\\s+");
			String shortName = words.length >= 2 ? words[words.length - 2] + " " + words[words.length - 1] : name;
			String mode = null;
			for (String l : io.github.virtualplaygroundv1.hypixelslayer.client.slayer.RngMeter.loreLines(s)) {
				if (l.trim().startsWith("Attuned:")) mode = l.trim().substring(8).trim().toUpperCase(Locale.ROOT);
			}
			if (mode != null && !mode.equals(att)) return shortName + Lang.t(" (Modus wechseln)", " (switch mode)");
			return shortName;
		}
		return dagger(att);
	}

	/** Debug: Name und Beschreibung des gehaltenen Daggers einmal ins Log (um später auch den Modus prüfen zu können). */
	private static void logDagger(Minecraft mc) {
		ItemStack held = mc.player.getMainHandItem();
		String name = held.getHoverName().getString();
		boolean dagger = name.contains("Firedust") || name.contains("Burstfire") || name.contains("Heartfire") || name.contains("Pyrochaos")
				|| name.contains("Kindlebane") || name.contains("Mawdredge") || name.contains("Twilight") || name.contains("Deathripper");
		// Kurz: "Waffe: Deathripper Dagger (Modus Crystal)" bei jedem Wechsel von Waffe oder Modus
		String mode = "?";
		if (dagger) {
			for (String l : io.github.virtualplaygroundv1.hypixelslayer.client.slayer.RngMeter.loreLines(held)) {
				if (l.trim().startsWith("Attuned:")) mode = l.trim().substring(8).trim();
			}
		}
		String key = dagger ? name + " (Modus " + mode + ")" : "kein Dagger ('" + name + "')";
		if (key.equals(loggedDagger)) return;
		boolean first = loggedDagger.isEmpty();
		loggedDagger = key;
		if (!first || dagger) debug("Waffe: " + key);
	}

	/** Zuletzt ins Log geschriebene Inferno-Anzeige unter dem Fadenkreuz (nur Änderungen loggen). */
	private static String loggedInfernoLine = "";

	/** Welcher Dagger zu welcher Attunement passt (Firedust-Reihe: Ashen/Auric, Kindlebane-Reihe: Spirit/Crystal). */
	private static String dagger(String att) {
		return att.equals("ASHEN") || att.equals("AURIC") ? "Firedust / Burstfire / Heartfire / Pyrochaos" : "Kindlebane / Mawdredge / Twilight / Deathripper";
	}

	private static int attColor(String att) {
		return switch (att) {
			case "ASHEN" -> 0x9AA4B2;
			case "SPIRIT" -> 0xFFFFFF;
			case "AURIC" -> 0xFFD84D;
			default -> 0x5EEAD4; // CRYSTAL
		};
	}

	// ------------------------------------------------------------------ Revenant Horror

	private static void revenant(Minecraft mc, Boss b, Entity center) {
		String up = b.stack.toUpperCase(Locale.ROOT);
		// Thermonuclear: das Timer-Schild zeigt "Boom! 02:29", der Boss lädt ~6 s auf und nimmt keinen Schaden
		boolean boom = b.stack.contains("Boom!");
		if (boom && !b.boom) {
			debug("Thermonuclear beginnt");
			if (on(SlayerOptions.REV_THERMO)) alert("thermo" + b.plateId + "_" + System.currentTimeMillis() / 1000, "THERMONUCLEAR!",
					Lang.t("Explosion – weg vom Boss!", "Explosion – get away!"), SlayerOptions.alertColor(SlayerOptions.REV_THERMO_COLOR, 0xFF4D5E), true);
		}
		b.boom = boom;
		// Gemessen 2026-12-09 (Rev T4): Timer-Schild "ENRAGED 02:13" – nur beim Wechsel melden, nicht alle 10 s erneut
		boolean enraged = up.contains("ENRAGE");
		if (enraged && !b.enraged) {
			debug("Enrage beginnt");
			if (on(SlayerOptions.REV_ENRAGE)) alert("enrage" + b.plateId + "_" + System.currentTimeMillis(), "ENRAGE!", Lang.t("Boss macht mehr Schaden", "Boss deals more damage"), SlayerOptions.alertColor(SlayerOptions.REV_ENRAGE_COLOR, 0xFF4D5E), true);
		}
		b.enraged = enraged;
		// Vorwarnung: gemessen 2026-12-09 stand ~6 s vor "ENRAGED" das Timer-Schild auf "Mad 02:19"
		boolean mad = !enraged && MAD.matcher(b.stack).find();
		if (mad && !b.mad) {
			debug("Mad (Enrage kommt gleich)");
			if (SlayerConfig.active(SlayerOptions.REV_ENRAGE_WARN)) alert("mad" + b.plateId + "_" + System.currentTimeMillis(),
					Lang.t("ENRAGE GLEICH!", "ENRAGE SOON!"), Lang.t("Boss macht gleich mehr Schaden", "Boss will deal more damage soon"), SlayerOptions.alertColor(SlayerOptions.REV_ENRAGE_WARN_COLOR, 0xFFB547), true);
		} else if (!mad && b.mad) {
			debug("Mad vorbei" + (enraged ? " – Enrage" : ""));
		}
		b.mad = mad;
		// TNT: Hypixel nutzt einen Rüstungsständer mit TNT auf dem Kopf (Explosive Assault)
		AABB area = center.getBoundingBox().inflate(16, 10, 16);
		for (Entity e : mc.level.getEntities(center, area)) {
			boolean isTnt = e instanceof PrimedTnt || (e instanceof FallingBlockEntity f && f.getBlockState().is(Blocks.TNT))
					|| (e instanceof ArmorStand s && s.getItemBySlot(EquipmentSlot.HEAD).is(Items.TNT));
			if (!isTnt) continue;
			tnt.put(e.getId(), e instanceof PrimedTnt p ? p.getFuse() : -1);
			if (on(SlayerOptions.REV_TNT) && e.distanceToSqr(mc.player) < 6 * 6) {
				alert("tnt_" + System.currentTimeMillis() / 8000, "TNT!", Lang.t("Ausweichen!", "Dodge!"), SlayerOptions.alertColor(SlayerOptions.REV_TNT_COLOR, 0xFF4D5E), true);
			}
		}
	}

	// ------------------------------------------------------------------ Sven Packmaster

	private static void sven(Minecraft mc, Boss b, Entity center) {
		// 0.28: Welpen heißen jetzt "Warrior/Ranger/Howling/Explosive Wolf" (T1–T4: Alpha Chief Pups ab 50 % HP,
		// T5: vier Alpha Chiefs von Anfang an, bis ~25 m entfernt). Jeder trägt ein eigenes "… SLAYER BOSS"-Schild.
		long now = System.currentTimeMillis();
		Entity bossMob = b.mobId >= 0 ? mc.level.getEntity(b.mobId) : null;
		// Gemessen 2026-12-08 (T5, 58 von 61 Fällen): Beim Besetzen wird der Boss unsichtbar und steht exakt (0,0 m) im
		// besetzten Chief; sein Namensschild wandert mit, d. h. der Chief-Stapel enthält dann "Packmaster Soul".
		boolean bossInvisible = bossMob != null && bossMob.isInvisible();
		AABB area = center.getBoundingBox().inflate(b.t5 ? 30 : 15, 8, b.t5 ? 30 : 15);
		StringBuilder names = new StringBuilder();
		Map<Integer, String> chiefs = new LinkedHashMap<>();
		int possessed = -1;
		String possessedName = null;
		double possessedDist = Double.MAX_VALUE;
		double nearest = Double.MAX_VALUE;
		for (Entity e : mc.level.getEntities(center, area)) {
			String t = text(e);
			Matcher cm = SVEN_CHIEF.matcher(t);
			if (!cm.find() || !t.contains("❤") || t.matches(".*\\s0/[\\d.,]+[kKmM]?❤.*")) continue;
			String stack = plateStack(mc, e);
			if (b.owner != null && !stack.contains(b.owner + "'")) continue; // Chiefs anderer Spieler
			pups++;
			if (names.length() > 0) names.append(", ");
			names.append(cm.group(1));
			Entity mob = findMob(mc, e, Type.SVEN, false);
			if (mob == null) continue;
			chiefs.put(mob.getId(), cm.group(1));
			if (b.t5 && bossMob != null) nearest = Math.min(nearest, mob.distanceTo(bossMob));
			if (!b.t5 || !bossInvisible) continue;
			// Gemessen: der besetzte Chief steht immer bei 0,0 m; Nachbarn kamen bis 0,7 m heran → eng (0,3 m) und den nächsten nehmen.
			// Das Namensschild taugt nicht als Signal: es landet auch im Stapel eines Chiefs, der nur daneben steht.
			double d = mob.distanceTo(bossMob);
			if (d < 0.3 && d < possessedDist) {
				possessed = mob.getId();
				possessedName = cm.group(1);
				possessedDist = d;
			}
		}
		// Gemessen 2026-12-08: Timer-Schild "Protected (25%) 7 03:47" = 25 % Resistenz je lebendem Welpen, 7 Bloodfrenzy;
		// T5 nach Chief-Kill "Vulnerable (5s)" – richtiger Chief ohne, falscher mit "Protected (80%)" (+5 Bloodfrenzy)
		int frenzy = -1, pct = 0, vuln = -1;
		Matcher tm = SVEN_TIMER.matcher(b.stack);
		if (tm.find()) {
			if (tm.group(1) != null) vuln = Integer.parseInt(tm.group(1));
			if (tm.group(2) != null) pct = Integer.parseInt(tm.group(2));
			frenzy = tm.group(3) != null ? Integer.parseInt(tm.group(3)) : 0;
		}
		if (frenzy != b.frenzy && frenzy >= 0) debug("Bloodfrenzy " + frenzy + (pct > 0 ? ", Resistenz " + pct + " %" : ""));
		b.frenzy = frenzy;
		String chiefKey = "chiefs:" + names;
		if (b.once.add(chiefKey)) debug("Welpen/Chiefs in der Nähe: " + (names.length() == 0 ? "keine" : names));

		if (!b.t5) {
			b.protPct = pct;
			for (int id : chiefs.keySet()) extraTargets.put(id, C_EXTRA);
		} else {
			if (b.possessedId >= 0 && possessed < 0 && now - b.lastPossDebug > 500) {
				b.lastPossDebug = now;
				debug(String.format(Locale.GERMAN, "Besetzung nicht gesehen: Boss unsichtbar=%s, nächster Chief %.2f m, seit %d ms",
						bossInvisible, nearest, now - b.possessedSeen));
			}
			svenT5(b, chiefs, possessed, possessedName, vuln, pct, now, bossInvisible);
			return;
		}
		boolean prot = pct > 0 || b.stack.contains("Protected") || pups > 0;
		if (prot && !b.protectedPhase) {
			debug("Welpen-Phase beginnt (" + pups + " Welpen)");
			if (on(SlayerOptions.SVEN_PUPS)) alert("pups" + b.plateId + "_" + System.currentTimeMillis() / 1000, Lang.t("WELPEN!", "PUPS!"),
					Lang.t("Welpen töten – Boss geschützt", "Kill the pups – boss protected"), SlayerOptions.alertColor(SlayerOptions.SVEN_PUPS_COLOR, 0xFFB547), true);
		} else if (!prot && b.protectedPhase) {
			debug("Welpen-Phase vorbei");
			if (on(SlayerOptions.SVEN_PUPS)) alert("pupsend" + b.plateId + "_" + System.currentTimeMillis() / 1000, Lang.t("WELPEN WEG!", "PUPS GONE!"),
					Lang.t("Jetzt wieder Schaden machen", "Deal damage again"), SlayerOptions.alertColor(SlayerOptions.SVEN_PUPS_COLOR, 0x4ADE80), false);
		}
		b.protectedPhase = prot;
	}

	/**
	 * Sven T5 (Packmaster Soul), gemessen 2026-12-08: Alle Chiefs werden ~2 s unsichtbar und tauschen die Plätze, dann
	 * springt der (unsichtbare) Boss in einen Chief. Den besetzten Chief töten → "Vulnerable (5s)", Boss nimmt Schaden.
	 * Einen anderen töten → Spectrerush, "Vulnerable (5s) Protected (80%)", +5 Bloodfrenzy. Das Leben bleibt bei 66 %
	 * und 33 % stehen, bis wieder ein besetzter Chief stirbt; ab 33 % (Polterage) wird nicht mehr besetzt.
	 */
	private static void svenT5(Boss b, Map<Integer, String> chiefs, int possessed, String possessedName, int vuln, int pct, long now,
							   boolean bossInvisible) {
		// Nach einem Kill (verwundbar) steckt der Boss in keinem Chief mehr
		if (vuln >= 0) { possessed = -1; b.killSincePoss = true; }
		if (possessed >= 0) {
			// Derselbe Chief ohne Kill dazwischen = dieselbe Besetzung (der Abstand flackert beim Teleport)
			boolean sameAsBefore = possessed == b.lastPossessedId && !b.killSincePoss;
			if (!sameAsBefore) b.killSincePoss = false;
			if (possessed != b.possessedId && !sameAsBefore) {
				debug("Besetzt: " + possessedName + " (Boss " + Format.fixedShort(b.curHp) + ")");
				b.vulnAnnounced = 0; // neue Besetzung → der nächste Kill wird wieder gemeldet
				if (on(SlayerOptions.SVEN_POSSESSED) && isOwn(b)) {
					alert("poss" + b.plateId + "_" + possessed, Lang.t("TÖTE ", "KILL ") + possessedName.toUpperCase(Locale.ROOT) + " WOLF",
							Lang.t("Der Boss steckt im " + possessedName + " Wolf", "The boss is inside the " + possessedName + " Wolf"), SlayerOptions.alertColor(SlayerOptions.SVEN_POSSESSED_COLOR, 0x4ADE80), true);
				}
			}
			b.possessedId = possessed;
			b.lastPossessedId = possessed;
			b.possessedName = possessedName;
			b.possessedSeen = now;
		// Solange der Boss unsichtbar bleibt, steckt er noch im Chief, auch wenn der Abstand kurz größer wird
		} else if (b.possessedId >= 0 && (vuln >= 0 || (now - b.possessedSeen > 1500 && !bossInvisible) || !chiefs.containsKey(b.possessedId))) {
			debug("Besetzung beendet (" + (vuln >= 0 ? "verwundbar" : !chiefs.containsKey(b.possessedId) ? "Chief weg" : "Boss wieder sichtbar") + ")");
			b.possessedId = -1;
			b.possessedName = null;
		}
		// Das Schild "Vulnerable (5s)" flackert manchmal kurz weg – dieselbe Verwundbarkeit nur einmal melden
		if (vuln >= 0 && b.vulnerable < 0 && now - b.vulnAnnounced > 6000) {
			b.vulnAnnounced = now;
			boolean wrong = pct > 0;
			debug(wrong ? "Falscher Chief getötet: Spectrerush, Boss " + pct + " % geschützt" : "Richtiger Chief: Boss verwundbar");
			if (on(SlayerOptions.SVEN_POSSESSED) && isOwn(b)) {
				if (wrong) alert("wrong" + b.plateId + "_" + now / 3000, Lang.t("FALSCHER CHIEF!", "WRONG CHIEF!"),
						Lang.t("Spectrerush – Boss " + pct + " % geschützt", "Spectrerush – boss " + pct + "% protected"), SlayerOptions.alertColor(SlayerOptions.SVEN_POSSESSED_COLOR, 0xFF4D5E), true);
				else alert("vuln" + b.plateId + "_" + now / 3000, Lang.t("VERWUNDBAR!", "VULNERABLE!"),
						Lang.t("Jetzt Schaden auf den Boss", "Damage the boss now"), SlayerOptions.alertColor(SlayerOptions.SVEN_POSSESSED_COLOR, 0x4ADE80), true);
			}
		}
		b.vulnerable = vuln;
		b.protPct = pct;
		b.protectedPhase = false;
		if (isOwn(b)) ownT5Chiefs.addAll(chiefs.keySet());
		if (!on(SlayerOptions.SVEN_POSSESSED)) {
			for (int id : chiefs.keySet()) extraTargets.put(id, C_EXTRA);
			return;
		}
		for (int id : chiefs.keySet()) {
			extraTargets.put(id, b.possessedId < 0 ? C_EXTRA : id == b.possessedId ? C_GOOD : C_BAD);
		}
		if (b.possessedId >= 0 && isOwn(b)) possessedTarget = b.possessedId;
	}

	private static String t5PhaseText(Boss b) {
		int phase = t5Phase(b);
		String name = switch (phase) {
			case 1 -> Lang.t("1/3 Besetzung", "1/3 Possession");
			case 2 -> "2/3 Dematerialization";
			default -> "3/3 Polterage";
		};
		String state = b.vulnerable >= 0 ? (b.protPct > 0 ? Lang.t("falscher Chief, ", "wrong chief, ") + b.protPct + " %"
				: Lang.t("verwundbar ", "vulnerable ") + b.vulnerable + " s")
				: b.possessedName != null ? Lang.t("in ", "in ") + b.possessedName
				: phase == 3 ? Lang.t("Schaden", "Damage") : Lang.t("wählt Chief …", "choosing chief …");
		return name + " · " + state;
	}

	/** T5-Phase aus dem Leben: 1 = über 66 %, 2 = Dematerialization (bis 33 %), 3 = Polterage. */
	private static int t5Phase(Boss b) {
		if (b.maxHp <= 0 || b.curHp < 0) return 1;
		double pct = b.curHp * 100.0 / b.maxHp;
		return pct > 66.5 ? 1 : pct > 33.5 ? 2 : 3;
	}

	/** Alle Schilder direkt über/unter einem Namensschild. */
	private static String plateStack(Minecraft mc, Entity plate) {
		AABB box = new AABB(plate.getX() - 0.8, plate.getY() - 4, plate.getZ() - 0.8, plate.getX() + 0.8, plate.getY() + 1.5, plate.getZ() + 0.8);
		StringBuilder sb = new StringBuilder(text(plate));
		for (Entity e : mc.level.getEntities(plate, box)) {
			String t = text(e).trim();
			if (!t.isEmpty()) sb.append(" | ").append(t);
		}
		return sb.toString();
	}

	// ------------------------------------------------------------------ Tarantula Broodfather

	private static void tarantula(Minecraft mc, Boss b, Entity mob, Entity center) {
		AABB area = center.getBoundingBox().inflate(16, 8, 16);
		int eggsBefore = b.eggs;
		Set<Integer> ownEggs = new HashSet<>();
		b.companions.clear();
		for (Entity e : mc.level.getEntities(center, area)) {
			if (e == mob) continue;
			String t = Sidebar.entityText(e);
			// T5: der Boss besteht aus mehreren Spinnen – Phase 1 zwei übereinander, Phase 2 "Grumm" und "Dinnerbone"
			// (verkehrt herum). Die sichtbaren gehören zur Markierung, das unsichtbare Treffer-Mob in der Mitte nicht.
			if (e instanceof Spider && mob != null && !e.isInvisible()) {
				String name = e.hasCustomName() && e.getCustomName() != null ? e.getCustomName().getString() : "";
				boolean twin = (name.equals("Grumm") || name.equals("Dinnerbone")) && e.distanceToSqr(mob) < 3 * 3;
				boolean stacked = horizontalDistSqr(e, mob) < 0.8 * 0.8 && Math.abs(e.getY() - mob.getY()) < 3;
				if (twin || stacked) {
					b.companions.add(e.getId());
					continue;
				}
			}
			// Kleine Spinnen in Boss-Nähe
			if (e instanceof Spider && e.distanceToSqr(center) < 10 * 10 && on(SlayerOptions.TARA_SPIDERS)) {
				extraTargets.put(e.getId(), C_EXTRA);
			}
			// Eier: Schild mit "Egg", Rüstungsständer mit Kopf. Gemessen (T5): die eigenen liegen im Ring 3–10 m um den
			// Boss. Weiter weg bzw. näher an einem fremden Tarantula = fremde Eier (die lösten falsche Meldungen aus).
			boolean egg = t.contains("Egg");
			if (!egg && e instanceof ArmorStand stand && t.isEmpty()) {
				ItemStack head = stand.getItemBySlot(EquipmentSlot.HEAD);
				egg = !head.isEmpty() && (itemId(head).contains("egg") || head.is(Items.PLAYER_HEAD));
			}
			if (!egg) continue;
			double d = e.distanceTo(center);
			if (d < 2.5 || d > 10.5 || nearestBoss(mc, e, Type.TARANTULA) != b) continue;
			ownEggs.add(e.getId());
		}
		eggEntities.addAll(ownEggs);
		if (ticks % 4 == 0) {
			eggBlocks.clear();
			BlockPos c = center.blockPosition();
			BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
			for (int dx = -12; dx <= 12; dx++) {
				for (int dz = -12; dz <= 12; dz++) {
					for (int dy = -4; dy <= 4; dy++) {
						p.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
						BlockState s = mc.level.getBlockState(p);
						if (s.is(Blocks.TURTLE_EGG) || s.is(Blocks.DRAGON_EGG) || s.is(Blocks.SNIFFER_EGG) || s.is(Blocks.FROGSPAWN)) eggBlocks.add(p.immutable());
					}
				}
			}
		}
		int eggs = ownEggs.size() + eggBlocks.size();
		b.eggs = eggs;
		if (eggs > eggsBefore) {
			StringBuilder what = new StringBuilder();
			for (int id : ownEggs) {
				Entity e = mc.level.getEntity(id);
				if (e == null) continue;
				what.append(" | ").append(e.getClass().getSimpleName()).append(" '").append(text(e)).append("'");
				if (e instanceof LivingEntity le && !le.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) what.append(" Kopf=").append(itemId(le.getItemBySlot(EquipmentSlot.HEAD)));
				what.append(" ").append(Math.round(e.distanceTo(center))).append("m");
			}
			debug("Eier: " + eggs + " (Entities " + eggEntities.size() + ", Blöcke " + eggBlocks.size() + ")" + what);
		}
		// Eine Eier-Welle hat 8–12 Eier: erst ab 4 melden (einzelne Köpfe in der Nähe sind keine Eier-Phase)
		if (eggs == 0) b.eggAlerted = false;
		if (eggs >= 4 && !b.eggAlerted && on(SlayerOptions.TARA_EGGS)) {
			b.eggAlerted = true;
			alert("eggs" + b.plateId + "_" + System.currentTimeMillis(), Lang.t("EIER ZERSTÖREN!", "KILL EGGS!"), "", SlayerOptions.alertColor(SlayerOptions.TARA_EGGS_COLOR, 0xFF8A00), true);
		}
	}

	// ------------------------------------------------------------------ Riftstalker Bloodfiend

	private static void vampire(Boss b) {
		String up = b.stack.toUpperCase(Locale.ROOT);
		long t = System.currentTimeMillis();
		if (up.contains("TWINCLAWS") && on(SlayerOptions.VAMP_TWINCLAWS)) {
			alert("twin" + b.plateId + "_" + (t / 6_000), "TWINCLAWS!", Lang.t("Holy Ice benutzen!", "Use Holy Ice!"), SlayerOptions.alertColor(SlayerOptions.VAMP_TWINCLAWS_COLOR, 0x5EEAD4), true);
		}
		boolean stake = b.stack.contains("҉") || (b.maxHp > 0 && b.curHp > 0 && b.curHp <= b.maxHp * 0.2);
		if (stake && on(SlayerOptions.VAMP_STAKE)) alert("stake" + b.plateId, "STAKE!", Lang.t("Mit dem Steak Stake erledigen", "Finish it with the Steak Stake"), SlayerOptions.alertColor(SlayerOptions.VAMP_STAKE_COLOR, 0xFF4D5E), true);
		if (up.contains("ICHOR") && on(SlayerOptions.VAMP_ICHOR)) alert("ichor" + b.plateId + "_" + (t / 10_000), "ICHOR!", Lang.t("Blutpfütze – ausweichen", "Blood pool – move"), SlayerOptions.alertColor(SlayerOptions.VAMP_ICHOR_COLOR, 0xFF4D5E), true);
		if (up.contains("MANIA") && on(SlayerOptions.VAMP_ICHOR)) alert("mania" + b.plateId + "_" + (t / 10_000), "MANIA!", Lang.t("Boss im Rausch – aufpassen", "Boss in mania – careful"), SlayerOptions.alertColor(SlayerOptions.VAMP_ICHOR_COLOR, 0xFFB547), true);
	}

	// ------------------------------------------------------------------ Chat

	/** Chat-Signale (falls Hypixel Phasen auch im Chat meldet). */
	public static void onChat(String clean) {
		boolean any = false;
		for (Boss b : bosses.values()) any |= b.relevant;
		if (!any) return;
		// Blaze: "Strike using the ASHEN attunement on your dagger!" – nur noch als Ersatz, falls das Schild fehlt.
		// Keine "Falsche Waffe"-Meldung mehr: Hypixel schickt sie verzögert (oft nach dem Wechsel), das hat verwirrt (Test 2026-12-10).
		Matcher strike = STRIKE.matcher(clean);
		if (strike.find() && on(SlayerOptions.BLAZE_DAGGER)) {
			String att = strike.group(1);
			for (Boss b : bosses.values()) if (b.type == Type.INFERNO && isOwn(b) && b.attunement == null) setAttunement(b, att, "Chat");
		}
		// Thermonuclear und Enrage nur noch über das Timer-Schild ("Boom! 02:29", "ENRAGED 02:13"): Hypixel schreibt dazu
		// nichts in den Chat (in keinem Log gefunden), die Chat-Suche löste nur bei Spieler-Nachrichten wie "enraged" aus.
	}

	// ------------------------------------------------------------------ Meldungen

	private static boolean on(Option o) {
		return SlayerConfig.get(o);
	}

	/** Meldung einmal pro Schlüssel (innerhalb einer Minute). */
	private static void alert(String key, String title, String sub, int color, boolean urgent) {
		if (recentAlerts.containsKey(key)) return;
		recentAlerts.put(key, System.currentTimeMillis());
		alertAlways(title, sub, color);
		if (urgent) debug("Meldung: " + title + " – " + sub);
	}

	private static void alertAlways(String title, String sub, int color) {
		AlertHud.show(title, sub, color);
		if (SlayerConfig.get(SlayerOptions.BH_SOUND)) {
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1.6f));
		}
	}

	// ------------------------------------------------------------------ Anzeige unter dem Fadenkreuz

	/** Dauerhafte Hinweise unter dem Fadenkreuz (Hits, Dagger, Beacon-Countdown, Laser, Feuersäule). */
	public static void extractCenter(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.gui.screen() != null) return;
		List<String> texts = new ArrayList<>();
		List<Integer> colors = new ArrayList<>();
		long now = System.currentTimeMillis();
		Boss b = primary();
		if (b != null) {
			if (b.type == Type.VOIDGLOOM) {
				if (on(SlayerOptions.EMAN_BEACON)) {
					for (long since : beacons.values()) {
						double left = Math.max(0, (BEACON_MS - (now - since)) / 1000.0);
						texts.add("BEACON " + String.format(Format.locale(), "%.1f s", left));
						colors.add(0xFFFF2E4D);
					}
				}
				// Genau eine Phasen-Zeile: Laser (Restzeit) > Schild (Rest-Hits) > Schaden
				String phaseLine = null;
				int phaseColor = 0;
				if (b.laser && on(SlayerOptions.EMAN_LASER)) {
					phaseLine = Lang.t("LASER-PHASE · ", "LASER PHASE · ") + laserLeftText(b, now, "%.1f s");
					phaseColor = 0xFFC77DFF;
				} else if (b.laser) {
					phaseLine = null;
				} else if (b.hits > 0 && on(SlayerOptions.EMAN_HITS)) {
					phaseLine = Lang.t("SCHILD ZERSTÖREN · ", "SHIELD BREAK · ") + b.hits + " Hits";
					phaseColor = 0xFFE879F9;
				} else if (b.hits <= 0 && b.curHp != 0 && on(SlayerOptions.EMAN_WEAPON)) {
					phaseLine = Lang.t("NAHKAMPF / DPS", "MELEE / DPS");
					phaseColor = 0xFF4ADE80;
				}
				if (phaseLine != null) {
					texts.add(phaseLine);
					colors.add(phaseColor);
				}
				if (b.heads > 0 && on(SlayerOptions.EMAN_HEADS)) {
					texts.add(b.heads + Lang.t(" KÖPFE", " SKULLS"));
					colors.add(0xFFC77DFF);
				}
			}
			if (b.type == Type.INFERNO) {
				if (on(SlayerOptions.BLAZE_DAGGER)) {
					int from = texts.size();
					attunementLine(mc, b, texts, colors);
					// Dämonen-Phase: jeder Dämon mit eigenem Attunement
					for (Boss d : ownDemons()) if (d != b) attunementLine(mc, d, texts, colors);
					String shown = String.join(" || ", texts.subList(from, texts.size()));
					if (!shown.equals(loggedInfernoLine)) {
						loggedInfernoLine = shown;
						debug("Anzeige: " + (shown.isEmpty() ? "–" : shown));
					}
				}
				if (on(SlayerOptions.BLAZE_PILLAR)) {
					for (String p : pillars.values()) {
						texts.add(Lang.t("FEUERSÄULE · ", "FIRE PILLAR · ") + p);
						colors.add(0xFFFF8A00);
					}
				}
			}
			if (b.type == Type.REVENANT && b.mad && SlayerConfig.active(SlayerOptions.REV_ENRAGE_WARN)) {
				texts.add(Lang.t("ENRAGE KOMMT GLEICH", "ENRAGE INCOMING"));
				colors.add(0xFFFFB547);
			}
			if (b.type == Type.REVENANT && on(SlayerOptions.REV_THERMO) && b.boom) {
				texts.add(Lang.t("BOOM! – WEG VOM BOSS", "BOOM! – GET AWAY"));
				colors.add(0xFFFF4D5E);
			}
			if (b.type == Type.REVENANT && on(SlayerOptions.REV_TNT)) {
				for (int id : tnt.keySet()) {
					Entity t = mc.level.getEntity(id);
					if (t != null && t.distanceToSqr(mc.player) < 6 * 6) {
						texts.add("TNT!");
						colors.add(0xFFFF4D5E);
						break;
					}
				}
			}
			if (b.type == Type.SVEN && b.t5 && on(SlayerOptions.SVEN_POSSESSED)) {
				if (b.vulnerable >= 0) {
					texts.add(b.protPct > 0 ? Lang.t("FALSCHER CHIEF · BOSS ", "WRONG CHIEF · BOSS ") + b.protPct + Lang.t(" % GESCHÜTZT", "% PROTECTED")
							: Lang.t("BOSS VERWUNDBAR · ", "BOSS VULNERABLE · ") + b.vulnerable + " s");
					colors.add(b.protPct > 0 ? 0xFFFF4D5E : 0xFF4ADE80);
				} else if (b.possessedName != null) {
					texts.add(Lang.t("TÖTE ", "KILL ") + b.possessedName.toUpperCase(Locale.ROOT) + " WOLF");
					colors.add(0xFF4ADE80);
				}
			}
			if (b.type == Type.SVEN && on(SlayerOptions.SVEN_PUPS) && b.protectedPhase) {
				texts.add(pups + Lang.t(" WELPEN · BOSS GESCHÜTZT", " PUPS · BOSS PROTECTED"));
				colors.add(0xFFFFB547);
			}
			if (b.type == Type.TARANTULA && on(SlayerOptions.TARA_EGGS) && eggEntities.size() + eggBlocks.size() > 0) {
				texts.add(Lang.t("EIER ZERSTÖREN!", "KILL EGGS!"));
				colors.add(0xFFFF8A00);
			}
			if (b.type == Type.VAMPIRE && on(SlayerOptions.VAMP_TWINCLAWS) && b.stack.toUpperCase(Locale.ROOT).contains("TWINCLAWS")) {
				texts.add("TWINCLAWS – HOLY ICE");
				colors.add(0xFF5EEAD4);
			}
		}
		int cx = g.guiWidth() / 2;
		int y = g.guiHeight() / 2 + 14;
		for (int i = 0; i < texts.size(); i++) {
			Ui.drawCentered(g, mc.font, texts.get(i), Ui.ALERT_SUB, cx, y, colors.get(i), true);
			y += 12;
		}
	}

	// ------------------------------------------------------------------ Phasen-Anzeige (HUD)

	/** Eine Zeile der Phasen-Anzeige. */
	public record Line(String label, String value, int color, boolean title) {
		public Line(String label, String value, int color) {
			this(label, value, color, false);
		}
	}

	/** Wichtigster Boss: dein eigener, sonst der nächste relevante. */
	private static Boss primary() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return null;
		Boss best = null, ownDemon = null;
		double bestD = Double.MAX_VALUE;
		for (Boss b : bosses.values()) {
			if (!b.relevant) continue;
			if (isOwn(b)) {
				// Eigener Boss zuerst; die Dämonen nur, solange der Boss selbst weg ist (bzw. tote Dämonen-Schilder gar nicht)
				if (!b.demon) return b;
				if (b.curHp != 0 && ownDemon == null) ownDemon = b;
				continue;
			}
			Entity plate = mc.level.getEntity(b.plateId);
			double d = plate != null ? plate.distanceToSqr(mc.player) : Double.MAX_VALUE;
			if (d < bestD) {
				bestD = d;
				best = b;
			}
		}
		return ownDemon != null ? ownDemon : best;
	}

	/** Dein eigener Boss (ohne Dämonen), sonst null. */
	private static Boss ownBoss() {
		for (Boss b : bosses.values()) if (b.relevant && !b.demon && isOwn(b)) return b;
		return null;
	}

	/**
	 * Aktuelle Phase deines Bosses für die Zeitanalyse. DAMAGE = angreifbar (ob du wirklich Schaden machst, prüft die
	 * Zeitanalyse über das Leben). Ohne sichtbaren Boss: Dämonen-Phase (Inferno) oder "Boss weg".
	 */
	public static TimeAnalysis.Phase ownPhase() {
		Boss b = ownBoss();
		if (b == null || b.curHp == 0) {
			return !ownDemons().isEmpty() ? TimeAnalysis.Phase.DEMONS : TimeAnalysis.Phase.GONE;
		}
		return switch (b.type) {
			case VOIDGLOOM -> b.laser ? TimeAnalysis.Phase.LASER : b.hits > 0 ? TimeAnalysis.Phase.SHIELD : TimeAnalysis.Phase.DAMAGE;
			// T5: angreifbar nur, wenn verwundbar (richtiger Chief getötet) oder in der letzten Phase (Polterage)
			case SVEN -> b.t5 ? (b.vulnerable >= 0 || t5Phase(b) == 3 ? TimeAnalysis.Phase.DAMAGE : TimeAnalysis.Phase.CHIEFS)
					: b.protectedPhase ? TimeAnalysis.Phase.PUPS : TimeAnalysis.Phase.DAMAGE;
			case TARANTULA -> b.eggs > 0 ? TimeAnalysis.Phase.EGGS : TimeAnalysis.Phase.DAMAGE;
			case REVENANT -> b.boom ? TimeAnalysis.Phase.THERMO : TimeAnalysis.Phase.DAMAGE;
			case INFERNO, VAMPIRE -> TimeAnalysis.Phase.DAMAGE;
		};
	}

	/** {Schild-ID, aktuelles Leben} deines Bosses (Leben -1 = gerade nicht ablesbar, z. B. Hitshield), sonst null. */
	public static long[] ownHp() {
		Boss b = ownBoss();
		return b == null ? null : new long[] {b.plateId, b.curHp};
	}

	public static List<Line> hudLines() {
		List<Line> out = new ArrayList<>();
		Boss b = primary();
		if (b == null) return out;
		String title = b.demon ? b.type.display + " · " + Lang.t("Dämon ", "demon ") + demonName(b) : b.type.display + (b.t5 ? " V" : "");
		if (!isOwn(b)) title += " · " + b.owner;
		out.add(new Line("", title, 0xFFE879F9, true));
		if (b.maxHp > 0 && b.curHp >= 0) {
			int pct = (int) Math.round(b.curHp * 100.0 / b.maxHp);
			out.add(new Line(Lang.t("Leben: ", "Health: "), Format.fixedShort(b.curHp) + " / " + Format.fixedShort(b.maxHp) + " (" + pct + " %)",
					pct > 50 ? 0xFF4ADE80 : pct > 20 ? 0xFFFFB547 : 0xFFFF4D5E));
		}
		out.add(new Line("Phase: ", phase(b), 0xFFF0F3F6));
		if (b.timer >= 0) out.add(new Line(Lang.t("Zeit: ", "Time: "), String.format("%d:%02d", b.timer / 60, b.timer % 60), 0xFFF0F3F6));
		if (b.type == Type.INFERNO) {
			for (Boss d : ownDemons()) {
				if (d == b) continue;
				out.add(new Line(Lang.t("Dämon: ", "Demon: "), demonName(d) + (d.attunement != null ? " · " + d.attunement
						+ (d.attHits >= 0 ? " ♨" + d.attHits : "") : ""), 0xFFFF4D5E));
			}
		}
		return out;
	}

	private static String phase(Boss b) {
		long now = System.currentTimeMillis();
		return switch (b.type) {
			case VOIDGLOOM -> b.laser ? "Laser (" + laserLeftText(b, now, "%.0f s") + ")"
					: !beacons.isEmpty() ? "Beacon!"
					: b.hits > 0 ? "Hitshield (" + b.hits + ")"
					: b.heads > 0 ? Lang.t("Köpfe (", "Skulls (") + b.heads + ")"
					: Lang.t("Schaden", "Damage");
			case INFERNO -> b.attunement != null ? b.attunement + (b.attHits >= 0 ? " ♨" + b.attHits : "") + " · " + dagger(b.attunement).split(" ")[0]
					: b.demon || !ownDemons().isEmpty() ? Lang.t("Dämonen", "Demons")
					: Lang.t("Schaden", "Damage");
			case REVENANT -> b.boom ? "Thermonuclear!" : Lang.t("Schaden", "Damage");
			case SVEN -> (b.t5 ? t5PhaseText(b)
					: b.protectedPhase ? Lang.t("Welpen (", "Pups (") + pups + Lang.t(") · geschützt ", ") · protected ") + b.protPct + " %"
					: Lang.t("Schaden", "Damage"))
					+ (b.frenzy > 0 ? " · Bloodfrenzy " + b.frenzy : "");
			case TARANTULA -> eggEntities.size() + eggBlocks.size() > 0 ? Lang.t("Eier zerstören", "Kill eggs") : Lang.t("Schaden", "Damage");
			case VAMPIRE -> b.stack.toUpperCase(Locale.ROOT).contains("TWINCLAWS") ? "Twinclaws" : Lang.t("Schaden", "Damage");
		};
	}

	public static List<Line> hudPreview() {
		List<Line> out = new ArrayList<>();
		out.add(new Line("", "Voidgloom Seraph IV", 0xFFE879F9, true));
		out.add(new Line(Lang.t("Leben: ", "Health: "), "8,4M / 21,0M (40 %)", 0xFFFFB547));
		out.add(new Line("Phase: ", "Hitshield (12)", 0xFFF0F3F6));
		out.add(new Line(Lang.t("Zeit: ", "Time: "), "2:31", 0xFFF0F3F6));
		return out;
	}


	/** Markierungen (Umriss/Einfärben, siehe {@link EntityMarker}): eigener Boss grün, beim Sven T5 richtiger Chief grün, andere rot. */
	public static void updateMarks(Minecraft mc) {
		Map<Integer, Integer> marks = new HashMap<>();
		if (mc.level != null && mc.player != null) {
			if (on(SlayerOptions.BH_HIGHLIGHT)) {
				for (Boss b : bosses.values()) {
					if (!b.relevant || b.mobId < 0 || !isOwn(b) || (b.demon && b.curHp == 0)) continue;
					Entity mob = mc.level.getEntity(b.mobId);
					if (mob == null) continue;
					// Unsichtbare Treffer-Mobs nicht markieren (sonst erscheint z. B. beim Tarantula T5 eine "dritte Spinne")
					if (b.type != Type.TARANTULA || !mob.isInvisible()) marks.put(b.mobId, EntityMarker.GREEN);
					// Reiter und Reittier gehören dazu
					Entity root = mob.getRootVehicle();
					if (!(root instanceof ArmorStand) && !root.isInvisible()) marks.put(root.getId(), EntityMarker.GREEN);
					for (Entity p : root.getIndirectPassengers()) {
						if (!(p instanceof ArmorStand) && !(p instanceof Player) && !p.isInvisible()) marks.put(p.getId(), EntityMarker.GREEN);
					}
					for (int id : b.companions) marks.put(id, EntityMarker.GREEN);
				}
			}
			if (possessedTarget >= 0 && on(SlayerOptions.SVEN_POSSESSED)) {
				for (Map.Entry<Integer, Integer> e : extraTargets.entrySet()) {
					if (e.getValue() == C_BAD) marks.put(e.getKey(), EntityMarker.RED);
				}
				marks.put(possessedTarget, EntityMarker.GREEN);
			}
		}
		EntityMarker.setBossMarks(marks);
		Map<Integer, Integer> hide = new HashMap<>();
		int hideMode = SlayerConfig.choice(SlayerOptions.SVEN_HIDE_OTHERS);
		// Den ganzen Kampf über alle Chiefs ausblenden, außer dem, in dem der Boss gerade steckt
		if (hideMode > 0 && on(SlayerOptions.SVEN_POSSESSED)) {
			for (int id : ownT5Chiefs) {
				if (id != possessedTarget) hide.put(id, hideMode);
			}
		}
		EntityMarker.setHidden(hide);
	}
	// ------------------------------------------------------------------ Zeichnen in der Welt

	/** Wird nach dem Sammeln der Welt-Daten jedes Frames aufgerufen. */
	public static void render(LevelExtractionContext ctx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || bosses.isEmpty()) return;
		float partial = ctx.deltaTracker().getGameTimeDeltaPartialTick(false);
		try (Gizmos.TemporaryCollection ignored = mc.levelExtractor.collectPerFrameMainThreadGizmos()) {
			for (Boss b : bosses.values()) {
				if (!b.relevant || b.mobId < 0) continue;
				Entity mob = mc.level.getEntity(b.mobId);
				if (mob == null) continue;
				AABB box = lerpBox(mob, partial);
				if (on(SlayerOptions.BH_HITBOX)) Gizmos.cuboid(box, GizmoStyle.stroke(C_HITBOX, 2.5f));
			}
			if (on(SlayerOptions.BH_HITBOX)) {
				for (Map.Entry<Integer, Integer> e : extraTargets.entrySet()) {
					Entity t = mc.level.getEntity(e.getKey());
					if (t != null) Gizmos.cuboid(lerpBox(t, partial), GizmoStyle.stroke(e.getValue(), 2f)).setAlwaysOnTop();
				}
			}
			if (possessedTarget >= 0 && on(SlayerOptions.SVEN_POSSESSED)) {
				Entity t = mc.level.getEntity(possessedTarget);
				if (t != null) {
					AABB box = lerpBox(t, partial).inflate(0.1);
					Gizmos.billboardText(Lang.t("TÖTEN", "KILL"), box.getCenter().add(0, 1.4, 0),
							TextGizmo.Style.forColorAndCentered(C_GOOD).withScale(1.4f)).setAlwaysOnTop();
					if (on(SlayerOptions.SVEN_TRACER)) {
						// Linie von kurz vor deinen Augen (sonst sieht man nur einen Punkt) zur Mitte des richtigen Chiefs
						Vec3 eye = mc.player.getEyePosition(partial);
						Vec3 start = eye.add(mc.player.getViewVector(partial).scale(0.6));
						Gizmos.line(start, box.getCenter(), C_GOOD, 3f).setAlwaysOnTop();
					}
				}
			}
			if (on(SlayerOptions.EMAN_BEACON)) {
				long now = System.currentTimeMillis();
				for (Map.Entry<BlockPos, Long> e : beacons.entrySet()) {
					AABB box = new AABB(e.getKey()).inflate(0.03);
					Gizmos.cuboid(box, GizmoStyle.strokeAndFill(C_BEACON, 4f, 0x66FF2E4D)).setAlwaysOnTop();
					Vec3 c = box.getCenter();
					Gizmos.line(c, c.add(0, 40, 0), C_BEACON, 6f).setAlwaysOnTop();
					double left = Math.max(0, (BEACON_MS - (now - e.getValue())) / 1000.0);
					Gizmos.billboardText("BEACON " + String.format(Format.locale(), "%.1f", left), c.add(0, 1.2, 0),
							TextGizmo.Style.forColorAndCentered(C_BEACON).withScale(1.2f)).setAlwaysOnTop();
				}
				for (int id : flyingBeacons) {
					Entity t = mc.level.getEntity(id);
					if (t == null) continue;
					Vec3 pos = t.getPosition(partial);
					AABB box = new AABB(pos.x - 0.5, pos.y + 1.2, pos.z - 0.5, pos.x + 0.5, pos.y + 2.2, pos.z + 0.5);
					Gizmos.cuboid(box, GizmoStyle.strokeAndFill(C_BEACON, 3f, 0x44FF2E4D)).setAlwaysOnTop();
				}
			}
			if (on(SlayerOptions.EMAN_HEADS)) {
				for (int id : heads) {
					Entity t = mc.level.getEntity(id);
					if (t == null) continue;
					Vec3 pos = t.getPosition(partial);
					double top = pos.y + t.getBbHeight();
					AABB box = new AABB(pos.x - 0.35, top - 0.6, pos.z - 0.35, pos.x + 0.35, top + 0.1, pos.z + 0.35);
					Gizmos.cuboid(box, GizmoStyle.strokeAndFill(C_HEAD, 2.5f, 0x44C77DFF)).setAlwaysOnTop();
				}
			}
			if (on(SlayerOptions.REV_TNT)) {
				for (Map.Entry<Integer, Integer> e : tnt.entrySet()) {
					Entity t = mc.level.getEntity(e.getKey());
					if (t == null) continue;
					AABB box;
					if (t instanceof ArmorStand) {
						Vec3 pos = t.getPosition(partial);
						double top = pos.y + t.getBbHeight();
						box = new AABB(pos.x - 0.4, top - 0.7, pos.z - 0.4, pos.x + 0.4, top + 0.1, pos.z + 0.4);
					} else {
						box = lerpBox(t, partial).inflate(0.1);
					}
					Gizmos.cuboid(box, GizmoStyle.strokeAndFill(C_TNT, 3f, 0x55FF4D5E)).setAlwaysOnTop();
					if (e.getValue() >= 0) {
						Gizmos.billboardText(String.format(Format.locale(), "%.1f s", e.getValue() / 20.0), box.getCenter().add(0, 1, 0),
								TextGizmo.Style.forColorAndCentered(C_TNT)).setAlwaysOnTop();
					}
				}
			}
			if (on(SlayerOptions.TARA_EGGS)) {
				for (int id : eggEntities) {
					Entity t = mc.level.getEntity(id);
					if (t == null) continue;
					Vec3 pos = t.getPosition(partial);
					double top = pos.y + t.getBbHeight();
					AABB box = new AABB(pos.x - 0.4, top - 0.7, pos.z - 0.4, pos.x + 0.4, top + 0.1, pos.z + 0.4);
					Gizmos.cuboid(box, GizmoStyle.strokeAndFill(C_EGG, 3f, 0x55FF8A00)).setAlwaysOnTop();
					Gizmos.billboardText(Lang.t("EI", "EGG"), box.getCenter().add(0, 0.8, 0), TextGizmo.Style.forColorAndCentered(C_EGG)).setAlwaysOnTop();
				}
				for (BlockPos pos : eggBlocks) {
					AABB box = new AABB(pos).inflate(0.03);
					Gizmos.cuboid(box, GizmoStyle.strokeAndFill(C_EGG, 3f, 0x55FF8A00)).setAlwaysOnTop();
					Gizmos.billboardText(Lang.t("EI", "EGG"), box.getCenter().add(0, 0.9, 0), TextGizmo.Style.forColorAndCentered(C_EGG)).setAlwaysOnTop();
				}
			}
		}
	}

	private static AABB lerpBox(Entity e, float partial) {
		return e.getBoundingBox().move(e.getPosition(partial).subtract(e.position()));
	}

	// ------------------------------------------------------------------ Hilfsfunktionen

	private static Type typeOf(String name) {
		if (name.contains("Revenant Horror") || name.contains("Atoned Horror")) return Type.REVENANT;
		if (name.contains("Tarantula Broodfather") || name.contains("Conjoined Brood")) return Type.TARANTULA;
		if (name.contains("Sven Packmaster") || name.contains("Packmaster Soul")) return Type.SVEN;
		if (name.contains("Voidgloom Seraph")) return Type.VOIDGLOOM;
		String up = name.toUpperCase(Locale.ROOT);
		if (name.contains("Inferno Demonlord") || up.contains("QUAZII") || up.contains("TYPHOEUS")) return Type.INFERNO;
		if (name.contains("Bloodfiend")) return Type.VAMPIRE;
		return null;
	}

	private static double horizontalDistSqr(Entity a, Entity b) {
		double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
		return dx * dx + dz * dz;
	}

	/** Schild-Text bereinigt, Kreis-Buchstaben (ⓆⓊⒶⓏⒾⒾ) in normale Buchstaben umgewandelt. */
	private static String text(Entity e) {
		String s = Sidebar.entityText(e).replace("\n", " ");
		StringBuilder sb = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c >= 'Ⓐ' && c <= 'Ⓩ') c = (char) ('A' + (c - 'Ⓐ'));
			else if (c >= 'ⓐ' && c <= 'ⓩ') c = (char) ('a' + (c - 'ⓐ'));
			sb.append(c);
		}
		return sb.toString();
	}

	/** Besitzer aus dem Schild "Name' SLAYER BOSS" direkt am Boss-Schild, sonst null (auch für den Carry-Tracker). */
	public static String ownerTag(Minecraft mc, Entity plate) {
		AABB box = new AABB(plate.getX() - 0.8, plate.getY() - 4, plate.getZ() - 0.8, plate.getX() + 0.8, plate.getY() + 1.5, plate.getZ() + 0.8);
		String owner = null;
		double best = Double.MAX_VALUE;
		for (Entity e : mc.level.getEntities(plate, box)) {
			Matcher m = OWNER_TAG.matcher(text(e));
			double d = horizontalDistSqr(e, plate);
			if (m.find() && d < best) {
				best = d;
				owner = m.group(1);
			}
		}
		return owner;
	}

	private static String itemId(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
	}

	private static String cap(String s) {
		return s.charAt(0) + s.substring(1).toLowerCase(Locale.ROOT);
	}

	private static void debug(String message) {
		if (SlayerConfig.get(SlayerOptions.DEBUG)) HypixelSlayer.LOGGER.info("[Boss] {}", message);
	}

	/** Debug: alles rund um den Boss ins Log, damit die Phasen-Signale im Spiel nachgemessen werden können. */
	private static void dump(Minecraft mc, Boss b, Entity center) {
		Entity mob = b.mobId >= 0 ? mc.level.getEntity(b.mobId) : null;
		debug(b.type.display + " von " + b.owner + ": Mob " + (mob != null ? mob.getClass().getSimpleName()
				+ (mob.isPassenger() ? " (reitet " + mob.getVehicle().getClass().getSimpleName() + ")" : "")
				+ (mob.isInvisible() ? " (unsichtbar)" : "") : "nicht gefunden")
				+ ", Leben " + b.curHp + "/" + b.maxHp + ", Stapel: " + b.stack);
		List<String> near = new ArrayList<>();
		for (Entity e : mc.level.getEntities(center, center.getBoundingBox().inflate(12, 6, 12))) {
			if (e instanceof Player p && p.getUUID().version() == 4) continue;
			StringBuilder s = new StringBuilder(e.getClass().getSimpleName());
			String t = Sidebar.entityText(e).replace("\n", " / ");
			if (!t.isEmpty()) s.append(" '").append(t).append("'");
			if (e instanceof LivingEntity le) {
				ItemStack head = le.getItemBySlot(EquipmentSlot.HEAD), hand = le.getMainHandItem();
				if (!head.isEmpty()) s.append(" Kopf=").append(itemId(head));
				if (!hand.isEmpty()) s.append(" Hand=").append(itemId(hand));
			}
			if (e instanceof FallingBlockEntity f) s.append(" Block=").append(f.getBlockState().getBlock().getName().getString());
			if (e.isPassenger()) s.append(" reitet");
			if (e.isInvisible() && !(e instanceof ArmorStand)) s.append(" unsichtbar");
			s.append(" ").append(Math.round(e.distanceTo(center))).append("m");
			near.add(s.toString());
			if (near.size() >= 30) break;
		}
		if (!near.isEmpty()) debug("  In der Nähe: " + String.join(" | ", near));
		if (!beacons.isEmpty()) debug("  Beacons: " + beacons.keySet());
		if (!eggBlocks.isEmpty()) debug("  Ei-Blöcke: " + eggBlocks);
	}
}
