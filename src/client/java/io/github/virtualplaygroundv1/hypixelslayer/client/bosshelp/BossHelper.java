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
		// Revenant
		boolean boom;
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
	/** Dämonen: Schild-ID → Text. */
	private static final Map<Integer, String> demons = new HashMap<>();
	private static int pups = 0;
	/** Sven T5: Wolf, in dem der eigene Boss gerade steckt (-1 = keiner). */
	private static int possessedTarget = -1;

	/** Gemeldete Ereignisse mit Zeitpunkt (damit dieselbe Meldung nicht dauernd kommt). */
	private static final Map<String, Long> recentAlerts = new HashMap<>();

	private static int ticks = 0;
	private static final Pattern HP = Pattern.compile("([\\d.,]+[kKmMbB]?)(?:/([\\d.,]+[kKmMbB]?))?❤");
	private static final Pattern HITS = Pattern.compile("(\\d+) Hits?\\b");
	/** Timer am Zeilenende: "02:57", "Boom! 02:29", "Protected 03:53", "ASHEN ♨8 04:19". */
	private static final Pattern TIMER = Pattern.compile("(?:^|\\s)(\\d{1,2}):(\\d{2})$");
	/** Hypixel hängt an jeden Slayer-Boss "Steve's SLAYER BOSS" bzw. "Alex' SLAYER BOSS". */
	private static final Pattern OWNER_TAG = Pattern.compile("(\\w{1,16})'s? SLAYER BOSS");
	private static final Pattern ATTUNE_LINE = Pattern.compile("^(ASHEN|SPIRIT|AURIC|CRYSTAL) ♨\\d+");
	private static final Pattern STRIKE = Pattern.compile("Strike using the (ASHEN|SPIRIT|AURIC|CRYSTAL) attunement");
	/** So lange (ms) darf der Boss kurz absteigen, ohne dass die Laser-Phase als beendet gilt. */
	private static final long LASER_GRACE_MS = 1500;
	/**
	 * Sven-Timer-Schild (0.28): "03:59", "13 03:49", "Protected (25%) 7 03:47", T5: "Vulnerable (5s) Protected (80%) 5 03:52".
	 * Gruppen: 1 = verwundbar (s), 2 = Resistenz %, 3 = Bloodfrenzy-Stapel. Vor der Stapel-Zahl steht ein Icon aus dem
	 * Hypixel-Ressourcenpaket (Privatbereich, gemessen U+E02F), das hier übersprungen wird.
	 */
	private static final Pattern SVEN_TIMER = Pattern.compile(
			"(?:^|\\| )(?:Vulnerable \\((\\d+)s\\) ?)?(?:Protected \\((\\d+)%\\) ?)?(?:[\\p{Co}\\p{So}]? ?(\\d{1,3}) )?\\d{1,2}:\\d{2}(?= \\||$)");
	/** Sven-Welpen bzw. T5-Alpha-Chiefs (0.28): "[Lv184]  ☠ Warrior Wolf 625k/625k❤". */
	private static final Pattern SVEN_CHIEF = Pattern.compile("(Warrior|Ranger|Howling|Explosive) Wolf");
	private static final Pattern PILLAR =Pattern.compile("(\\d+)s (\\d+) hits?");
	private static final String[] ATTUNEMENTS = {"ASHEN", "SPIRIT", "AURIC", "CRYSTAL"};
	private static final int FRESH_TIMER = 170;
	private static final int OWNER_RADIUS = 15;
	/** So lange (ms) hat man laut Hypixel Zeit, den Beacon zu zerstören. */
	private static final long BEACON_MS = 5_000;

	// Farben (ARGB)
	private static final int C_HITBOX = 0xFFFFFFFF;
	private static final int C_HIGHLIGHT = 0xFF22D3EE;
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
		demons.clear();
		pups = 0;
		possessedTarget = -1;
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
		if (!anyEman) beacons.clear();
		if (!anyTara) eggBlocks.clear();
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
		demons.clear();
	}

	/** Schild, Stapel, Leben, Timer, Besitzer und das Mob-Entity eines Bosses aktualisieren. */
	private static void update(Minecraft mc, Entity plate, Boss b, long now) {
		b.plateName = text(plate);
		if (b.plateName.contains("Atoned Horror") || b.plateName.contains("Conjoined Brood") || b.plateName.contains("Packmaster Soul")) b.t5 = true;

		// Stapel: alle Schilder direkt über/unter dem Namensschild. Timer und Besitzer-Schild jeweils vom nächstgelegenen.
		AABB box = new AABB(plate.getX() - 0.8, plate.getY() - 4, plate.getZ() - 0.8, plate.getX() + 0.8, plate.getY() + 1.5, plate.getZ() + 0.8);
		StringBuilder sb = new StringBuilder(b.plateName);
		b.timer = -1;
		double timerDist = Double.MAX_VALUE, tagDist = Double.MAX_VALUE;
		String tagOwner = null;
		for (Entity e : mc.level.getEntities(plate, box)) {
			String t = text(e).trim();
			if (t.isEmpty()) continue;
			sb.append(" | ").append(t);
			double d = horizontalDistSqr(e, plate);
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

		// Mob unter dem Schild (neu suchen, wenn weg oder zu weit vom Schild entfernt)
		Entity mob = b.mobId >= 0 ? mc.level.getEntity(b.mobId) : null;
		if (mob == null || mob.isRemoved() || horizontalDistSqr(mob, plate) > 4) {
			mob = findMob(mc, plate, b.type);
			b.mobId = mob != null ? mob.getId() : -1;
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
	private static Entity findMob(Minecraft mc, Entity plate, Type type) {
		AABB box = new AABB(plate.getX() - 1.5, plate.getY() - 4.5, plate.getZ() - 1.5, plate.getX() + 1.5, plate.getY() + 0.5, plate.getZ() + 1.5);
		Entity best = null;
		double bestScore = Double.MAX_VALUE;
		// Sven T5: Boss (lila Halsband) und besetzter Chief (rotes Halsband) stehen exakt übereinander
		String plateText = type == Type.SVEN ? text(plate) : "";
		boolean wantBoss = plateText.contains("Packmaster Soul"), wantChief = SVEN_CHIEF.matcher(plateText).find();
		for (Entity e : mc.level.getEntities(plate, box)) {
			if (!(e instanceof LivingEntity) || e instanceof ArmorStand || e == mc.player) continue;
			if (e instanceof Player p && p.getUUID().version() == 4) continue; // echte Spieler, keine NPC-Bosse
			double score = horizontalDistSqr(e, plate);
			if (!matchesType(e, type)) score += 100;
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

	private static boolean matchesType(Entity e, Type type) {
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
		// Laser-Phase: der Boss sitzt auf einem Rüstungsständer und ist unverwundbar. Hypixel lässt ihn am Anfang
		// kurz absteigen (gemessen: 0,5–1,8 s Reiten, kurze Pause, dann ~6 s), daher erst nach einer Pause beenden.
		boolean riding = mob != null && mob.isPassenger();
		if (riding) b.lastRiding = now;
		boolean laser = riding || (b.laser && now - b.lastRiding < LASER_GRACE_MS);
		if (laser && !b.laser) {
			b.laserSince = now;
			debug("Laser-Phase beginnt (Fahrzeug: " + mob.getVehicle().getClass().getSimpleName() + ")");
			if (on(SlayerOptions.EMAN_LASER)) alert("laser" + b.plateId, Lang.t("LASER-PHASE", "LASER PHASE"),
					Lang.t("Boss unverwundbar – ausweichen", "Boss invulnerable – dodge"), 0xC77DFF, true);
		} else if (!laser && b.laser) {
			debug("Laser-Phase vorbei nach " + (now - b.laserSince) / 1000.0 + " s");
			if (on(SlayerOptions.EMAN_LASER)) alert("laserend" + b.plateId, Lang.t("Laser vorbei!", "Laser over!"),
					Lang.t("Jetzt wieder Schaden machen", "Deal damage again"), 0x4ADE80, false);
		}
		b.laser = laser;

		if (b.hits > 0 && b.once.add("hitson")) debug("Hitshield beginnt: " + b.hits + " Treffer");
		if (b.hits <= 0) b.once.remove("hitson");

		// Köpfe (Nukekubi): Rüstungsständer mit Spielerkopf ohne Namen
		AABB area = center.getBoundingBox().inflate(16, 8, 16);
		int count = 0;
		for (Entity e : mc.level.getEntities(center, area)) {
			if (!(e instanceof ArmorStand stand)) continue;
			ItemStack head = stand.getItemBySlot(EquipmentSlot.HEAD);
			if (head.is(Items.BEACON) || stand.getMainHandItem().is(Items.BEACON)) {
				flyingBeacons.add(e.getId());
				if (on(SlayerOptions.EMAN_BEACON)) alert("beaconthrow" + e.getId(), "BEACON!", Lang.t("Beacon fliegt – gleich zerstören", "Beacon incoming – break it"), 0xFF2E4D, true);
				continue;
			}
			if (head.is(Items.PLAYER_HEAD) && Sidebar.entityText(e).isEmpty()) {
				heads.add(e.getId());
				count++;
			}
		}
		if (count > b.heads && on(SlayerOptions.EMAN_HEADS)) {
			alert("heads" + b.plateId + "_" + count, Lang.t("TOTENKÖPFE!", "SKULLS!"), count + Lang.t(" Köpfe wegschlagen", " heads to hit"), 0xC77DFF, true);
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
				if (beacons.putIfAbsent(pos, now) == null) {
					debug("Beacon-Block bei " + pos.toShortString());
					if (on(SlayerOptions.EMAN_BEACON)) alert("beacon" + pos.asLong(), "BEACON!", Lang.t("Sofort zerstören!", "Break it now!"), 0xFF2E4D, true);
				}
			}
		}
	}

	// ------------------------------------------------------------------ Inferno Demonlord

	private static void inferno(Minecraft mc, Boss b, Entity center) {
		Entity plate = mc.level.getEntity(b.plateId);
		String att = plate != null ? attunementAt(mc, plate) : null;
		if (att != null) setAttunement(b, att, "Schild");

		AABB area = center.getBoundingBox().inflate(25, 10, 25);
		for (Entity e : mc.level.getEntities(center, area)) {
			String t = text(e);
			if (t.isEmpty()) continue;
			Matcher m = PILLAR.matcher(t);
			if (m.find()) {
				pillars.put(e.getId(), t);
				if (on(SlayerOptions.BLAZE_PILLAR)) alert("pillar" + e.getId(), Lang.t("FEUERSÄULE!", "FIRE PILLAR!"), t, 0xFF8A00, true);
			}
			String up = t.toUpperCase(Locale.ROOT);
			if ((up.contains("QUAZII") || up.contains("TYPHOEUS")) && t.contains("❤")) {
				String name = up.contains("QUAZII") ? "Quazii" : "Typhoeus";
				boolean dead = t.contains(" 0/");
				String demonAtt = attunementAt(mc, e);
				demons.put(e.getId(), name + (demonAtt != null ? " · " + demonAtt : "") + (dead ? Lang.t(" (tot)", " (dead)") : ""));
				if (dead) continue;
				Entity mob = findMob(mc, e, Type.INFERNO);
				if (mob != null) extraTargets.put(mob.getId(), C_EXTRA);
				if (on(SlayerOptions.BLAZE_DEMONS)) {
					alert("demon" + e.getId(), Lang.t("DÄMON: ", "DEMON: ") + name.toUpperCase(Locale.ROOT),
							demonAtt != null ? dagger(demonAtt) + " · " + Lang.t("Modus ", "mode ") + cap(demonAtt) : "", 0xFF4D5E, true);
				}
			}
		}
	}

	/** Attunement-Schild ("ASHEN ♨8 04:19") direkt unter einem Namensschild. */
	private static String attunementAt(Minecraft mc, Entity plate) {
		AABB box = new AABB(plate.getX() - 0.5, plate.getY() - 3, plate.getZ() - 0.5, plate.getX() + 0.5, plate.getY() + 0.5, plate.getZ() + 0.5);
		String best = null;
		double bestD = Double.MAX_VALUE;
		for (Entity e : mc.level.getEntities(plate, box)) {
			Matcher m = ATTUNE_LINE.matcher(text(e).trim());
			if (!m.find()) continue;
			double d = horizontalDistSqr(e, plate) * 4 + Math.abs(plate.getY() - e.getY());
			if (d < bestD) {
				bestD = d;
				best = m.group(1);
			}
		}
		return best;
	}

	private static void setAttunement(Boss b, String att, String source) {
		if (att.equals(b.attunement)) return;
		debug("Attunement: " + att + " (" + source + ")");
		b.attunement = att;
		if (on(SlayerOptions.BLAZE_DAGGER)) alertAlways(att, dagger(att) + " · " + Lang.t("Modus ", "mode ") + cap(att), attColor(att));
	}

	/** Welcher Dagger zu welcher Attunement passt (Firedust-Reihe: Ashen/Auric, Kindlebane-Reihe: Spirit/Crystal). */
	private static String dagger(String att) {
		return att.equals("ASHEN") || att.equals("AURIC") ? "Firedust / Burstfire / Heartfire" : "Kindlebane / Mawdredge / Deathripper";
	}

	/** null = kein Dagger in der Hand, true = passt, false = falsch. */
	private static Boolean daggerMatches(Minecraft mc, String att) {
		String held = mc.player.getMainHandItem().getHoverName().getString();
		boolean fire = held.contains("Firedust") || held.contains("Burstfire") || held.contains("Heartfire");
		boolean kindle = held.contains("Kindlebane") || held.contains("Mawdredge") || held.contains("Deathripper");
		if (!fire && !kindle) return null;
		boolean needFire = att.equals("ASHEN") || att.equals("AURIC");
		return needFire == fire;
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
					Lang.t("Explosion – weg vom Boss!", "Explosion – get away!"), 0xFF4D5E, true);
		}
		b.boom = boom;
		if (up.contains("ENRAGE") && on(SlayerOptions.REV_ENRAGE)) {
			alert("enrage" + b.plateId + "_" + (System.currentTimeMillis() / 10_000), "ENRAGE!", Lang.t("Boss ist wütend", "Boss is enraged"), 0xFF4D5E, true);
		}
		// TNT: Hypixel nutzt einen Rüstungsständer mit TNT auf dem Kopf (Explosive Assault)
		AABB area = center.getBoundingBox().inflate(16, 10, 16);
		for (Entity e : mc.level.getEntities(center, area)) {
			boolean isTnt = e instanceof PrimedTnt || (e instanceof FallingBlockEntity f && f.getBlockState().is(Blocks.TNT))
					|| (e instanceof ArmorStand s && s.getItemBySlot(EquipmentSlot.HEAD).is(Items.TNT));
			if (!isTnt) continue;
			tnt.put(e.getId(), e instanceof PrimedTnt p ? p.getFuse() : -1);
			if (on(SlayerOptions.REV_TNT) && e.distanceToSqr(mc.player) < 6 * 6) {
				alert("tnt_" + System.currentTimeMillis() / 8000, "TNT!", Lang.t("Ausweichen!", "Dodge!"), 0xFF4D5E, true);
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
		for (Entity e : mc.level.getEntities(center, area)) {
			String t = text(e);
			Matcher cm = SVEN_CHIEF.matcher(t);
			if (!cm.find() || !t.contains("❤") || t.matches(".*\\s0/[\\d.,]+[kKmM]?❤.*")) continue;
			String stack = plateStack(mc, e);
			if (b.owner != null && !stack.contains(b.owner + "'")) continue; // Chiefs anderer Spieler
			pups++;
			if (names.length() > 0) names.append(", ");
			names.append(cm.group(1));
			Entity mob = findMob(mc, e, Type.SVEN);
			if (mob == null) continue;
			chiefs.put(mob.getId(), cm.group(1));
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
			svenT5(b, chiefs, possessed, possessedName, vuln, pct, now);
			return;
		}
		boolean prot = pct > 0 || b.stack.contains("Protected") || pups > 0;
		if (prot && !b.protectedPhase) {
			debug("Welpen-Phase beginnt (" + pups + " Welpen)");
			if (on(SlayerOptions.SVEN_PUPS)) alert("pups" + b.plateId + "_" + System.currentTimeMillis() / 1000, Lang.t("WELPEN!", "PUPS!"),
					Lang.t("Welpen töten – Boss geschützt", "Kill the pups – boss protected"), 0xFFB547, true);
		} else if (!prot && b.protectedPhase) {
			debug("Welpen-Phase vorbei");
			if (on(SlayerOptions.SVEN_PUPS)) alert("pupsend" + b.plateId + "_" + System.currentTimeMillis() / 1000, Lang.t("Welpen weg!", "Pups gone!"),
					Lang.t("Jetzt wieder Schaden machen", "Deal damage again"), 0x4ADE80, false);
		}
		b.protectedPhase = prot;
	}

	/**
	 * Sven T5 (Packmaster Soul), gemessen 2026-12-08: Alle Chiefs werden ~2 s unsichtbar und tauschen die Plätze, dann
	 * springt der (unsichtbare) Boss in einen Chief. Den besetzten Chief töten → "Vulnerable (5s)", Boss nimmt Schaden.
	 * Einen anderen töten → Spectrerush, "Vulnerable (5s) Protected (80%)", +5 Bloodfrenzy. Das Leben bleibt bei 66 %
	 * und 33 % stehen, bis wieder ein besetzter Chief stirbt; ab 33 % (Polterage) wird nicht mehr besetzt.
	 */
	private static void svenT5(Boss b, Map<Integer, String> chiefs, int possessed, String possessedName, int vuln, int pct, long now) {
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
					alert("poss" + b.plateId + "_" + possessed, Lang.t("TÖTE ", "KILL ") + possessedName.toUpperCase(Locale.ROOT),
							Lang.t("Der Boss steckt im " + possessedName + " Wolf", "The boss is inside the " + possessedName + " Wolf"), 0x4ADE80, true);
				}
			}
			b.possessedId = possessed;
			b.lastPossessedId = possessed;
			b.possessedName = possessedName;
			b.possessedSeen = now;
		} else if (b.possessedId >= 0 && (vuln >= 0 || now - b.possessedSeen > 1500 || !chiefs.containsKey(b.possessedId))) {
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
						Lang.t("Spectrerush – Boss " + pct + " % geschützt", "Spectrerush – boss " + pct + "% protected"), 0xFF4D5E, true);
				else alert("vuln" + b.plateId + "_" + now / 3000, Lang.t("VERWUNDBAR!", "VULNERABLE!"),
						Lang.t("Jetzt Schaden auf den Boss", "Damage the boss now"), 0x4ADE80, true);
			}
		}
		b.vulnerable = vuln;
		b.protPct = pct;
		b.protectedPhase = false;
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
		for (Entity e : mc.level.getEntities(center, area)) {
			if (e == mob) continue;
			String t = Sidebar.entityText(e);
			// Kleine Spinnen in Boss-Nähe
			if (e instanceof Spider && e.distanceToSqr(center) < 10 * 10 && on(SlayerOptions.TARA_SPIDERS)) {
				extraTargets.put(e.getId(), C_EXTRA);
			}
			// Eier: Schild mit "Egg", Rüstungsständer mit Ei/Kopf auf dem Kopf
			if (t.contains("Egg")) {
				eggEntities.add(e.getId());
			} else if (e instanceof ArmorStand stand && t.isEmpty()) {
				ItemStack head = stand.getItemBySlot(EquipmentSlot.HEAD);
				if (!head.isEmpty() && (itemId(head).contains("egg") || head.is(Items.PLAYER_HEAD))) eggEntities.add(e.getId());
			}
		}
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
		int eggs = eggEntities.size() + eggBlocks.size();
		b.eggs = eggs;
		if (eggs > eggsBefore) {
			StringBuilder what = new StringBuilder();
			for (int id : eggEntities) {
				Entity e = mc.level.getEntity(id);
				if (e == null) continue;
				what.append(" | ").append(e.getClass().getSimpleName()).append(" '").append(text(e)).append("'");
				if (e instanceof LivingEntity le && !le.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) what.append(" Kopf=").append(itemId(le.getItemBySlot(EquipmentSlot.HEAD)));
				what.append(" ").append(Math.round(e.distanceTo(center))).append("m");
			}
			debug("Eier: " + eggs + " (Entities " + eggEntities.size() + ", Blöcke " + eggBlocks.size() + ")" + what);
		}
		if (eggs > 0 && eggsBefore == 0 && on(SlayerOptions.TARA_EGGS)) {
			alert("eggs" + b.plateId + "_" + (System.currentTimeMillis() / 8_000), Lang.t("EIER!", "EGGS!"), eggs + Lang.t(" Eier zerstören", " eggs to break"), 0xFF8A00, true);
		}
	}

	// ------------------------------------------------------------------ Riftstalker Bloodfiend

	private static void vampire(Boss b) {
		String up = b.stack.toUpperCase(Locale.ROOT);
		long t = System.currentTimeMillis();
		if (up.contains("TWINCLAWS") && on(SlayerOptions.VAMP_TWINCLAWS)) {
			alert("twin" + b.plateId + "_" + (t / 6_000), "TWINCLAWS!", Lang.t("Holy Ice benutzen!", "Use Holy Ice!"), 0x5EEAD4, true);
		}
		boolean stake = b.stack.contains("҉") || (b.maxHp > 0 && b.curHp > 0 && b.curHp <= b.maxHp * 0.2);
		if (stake && on(SlayerOptions.VAMP_STAKE)) alert("stake" + b.plateId, "STAKE!", Lang.t("Mit dem Steak Stake erledigen", "Finish it with the Steak Stake"), 0xFF4D5E, true);
		if (up.contains("ICHOR") && on(SlayerOptions.VAMP_ICHOR)) alert("ichor" + b.plateId + "_" + (t / 10_000), "ICHOR!", Lang.t("Blutpfütze – ausweichen", "Blood pool – move"), 0xFF4D5E, true);
		if (up.contains("MANIA") && on(SlayerOptions.VAMP_ICHOR)) alert("mania" + b.plateId + "_" + (t / 10_000), "MANIA!", Lang.t("Boss im Rausch – aufpassen", "Boss in mania – careful"), 0xFFB547, true);
	}

	// ------------------------------------------------------------------ Chat

	/** Chat-Signale (falls Hypixel Phasen auch im Chat meldet). */
	public static void onChat(String clean) {
		boolean any = false;
		for (Boss b : bosses.values()) any |= b.relevant;
		if (!any) return;
		// Blaze: "Strike using the ASHEN attunement on your dagger!" kommt, wenn du mit dem falschen Modus schlägst
		Matcher strike = STRIKE.matcher(clean);
		if (strike.find() && on(SlayerOptions.BLAZE_DAGGER)) {
			String att = strike.group(1);
			for (Boss b : bosses.values()) if (b.type == Type.INFERNO && isOwn(b) && b.attunement == null) setAttunement(b, att, "Chat");
			alert("strike_" + (System.currentTimeMillis() / 2000), Lang.t("FALSCHER MODUS!", "WRONG MODE!"),
					Lang.t("Wechseln auf ", "Switch to ") + cap(att) + " · " + dagger(att), attColor(att), true);
		}
		String up = clean.toUpperCase(Locale.ROOT);
		if (up.contains("THERMONUCLEAR") && on(SlayerOptions.REV_THERMO)) {
			alert("thermochat_" + (System.currentTimeMillis() / 10_000), "THERMONUCLEAR!", Lang.t("Explosion – weg vom Boss!", "Explosion – get away!"), 0xFF4D5E, true);
		}
		if (up.contains("ENRAGE") && on(SlayerOptions.REV_ENRAGE)) {
			alert("enragechat_" + (System.currentTimeMillis() / 10_000), "ENRAGE!", Lang.t("Boss ist wütend", "Boss is enraged"), 0xFF4D5E, true);
		}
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
				if (b.laser && on(SlayerOptions.EMAN_LASER)) {
					texts.add("LASER " + String.format(Format.locale(), "%.1f s", (now - b.laserSince) / 1000.0));
					colors.add(0xFFC77DFF);
				}
				if (b.hits > 0 && on(SlayerOptions.EMAN_HITS)) {
					texts.add(b.hits + " HITS");
					colors.add(0xFFE879F9);
				}
				if (b.heads > 0 && on(SlayerOptions.EMAN_HEADS)) {
					texts.add(b.heads + Lang.t(" KÖPFE", " SKULLS"));
					colors.add(0xFFC77DFF);
				}
			}
			if (b.type == Type.INFERNO) {
				if (b.attunement != null && on(SlayerOptions.BLAZE_DAGGER)) {
					Boolean ok = daggerMatches(mc, b.attunement);
					String suffix = ok == null ? "" : ok ? " ✔" : Lang.t("  · FALSCHER DAGGER!", "  · WRONG DAGGER!");
					texts.add(b.attunement + suffix);
					colors.add(ok != null && !ok ? 0xFFFF4D5E : 0xFF000000 | attColor(b.attunement));
				}
				if (on(SlayerOptions.BLAZE_PILLAR)) {
					for (String p : pillars.values()) {
						texts.add(Lang.t("SÄULE ", "PILLAR ") + p);
						colors.add(0xFFFF8A00);
					}
				}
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
					texts.add(Lang.t("TÖTE: ", "KILL: ") + b.possessedName.toUpperCase(Locale.ROOT) + " WOLF");
					colors.add(0xFF4ADE80);
				}
			}
			if (b.type == Type.SVEN && on(SlayerOptions.SVEN_PUPS) && b.protectedPhase) {
				texts.add(pups + Lang.t(" WELPEN · BOSS GESCHÜTZT", " PUPS · BOSS PROTECTED"));
				colors.add(0xFFFFB547);
			}
			if (b.type == Type.TARANTULA && on(SlayerOptions.TARA_EGGS) && eggEntities.size() + eggBlocks.size() > 0) {
				texts.add((eggEntities.size() + eggBlocks.size()) + Lang.t(" EIER", " EGGS"));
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
		Boss best = null;
		double bestD = Double.MAX_VALUE;
		for (Boss b : bosses.values()) {
			if (!b.relevant) continue;
			if (isOwn(b)) return b;
			Entity plate = mc.level.getEntity(b.plateId);
			double d = plate != null ? plate.distanceToSqr(mc.player) : Double.MAX_VALUE;
			if (d < bestD) {
				bestD = d;
				best = b;
			}
		}
		return best;
	}

	public static List<Line> hudLines() {
		List<Line> out = new ArrayList<>();
		Boss b = primary();
		if (b == null) return out;
		String title = b.type.display + (b.t5 ? " V" : "");
		if (!isOwn(b)) title += " · " + b.owner;
		out.add(new Line("", title, 0xFFE879F9, true));
		if (b.maxHp > 0 && b.curHp >= 0) {
			int pct = (int) Math.round(b.curHp * 100.0 / b.maxHp);
			out.add(new Line(Lang.t("Leben: ", "Health: "), Format.fixedShort(b.curHp) + " / " + Format.fixedShort(b.maxHp) + " (" + pct + " %)",
					pct > 50 ? 0xFF4ADE80 : pct > 20 ? 0xFFFFB547 : 0xFFFF4D5E));
		}
		out.add(new Line("Phase: ", phase(b), 0xFFF0F3F6));
		if (b.timer >= 0) out.add(new Line(Lang.t("Zeit: ", "Time: "), String.format("%d:%02d", b.timer / 60, b.timer % 60), 0xFFF0F3F6));
		if (b.type == Type.INFERNO && !demons.isEmpty()) {
			for (String d : demons.values()) out.add(new Line(Lang.t("Dämon: ", "Demon: "), d, 0xFFFF4D5E));
		}
		return out;
	}

	private static String phase(Boss b) {
		long now = System.currentTimeMillis();
		return switch (b.type) {
			case VOIDGLOOM -> b.laser ? Lang.t("Laser (", "Laser (") + (now - b.laserSince) / 1000 + " s)"
					: !beacons.isEmpty() ? "Beacon!"
					: b.hits > 0 ? "Hitshield (" + b.hits + ")"
					: b.heads > 0 ? Lang.t("Köpfe (", "Skulls (") + b.heads + ")"
					: Lang.t("Schaden", "Damage");
			case INFERNO -> !demons.isEmpty() ? Lang.t("Dämonen", "Demons")
					: b.attunement != null ? b.attunement + " · " + dagger(b.attunement).split(" ")[0]
					: Lang.t("Schaden", "Damage");
			case REVENANT -> b.boom ? "Thermonuclear!" : Lang.t("Schaden", "Damage");
			case SVEN -> (b.t5 ? t5PhaseText(b)
					: b.protectedPhase ? Lang.t("Welpen (", "Pups (") + pups + Lang.t(") · geschützt ", ") · protected ") + b.protPct + " %"
					: Lang.t("Schaden", "Damage"))
					+ (b.frenzy > 0 ? " · Bloodfrenzy " + b.frenzy : "");
			case TARANTULA -> eggEntities.size() + eggBlocks.size() > 0 ? Lang.t("Eier (", "Eggs (") + (eggEntities.size() + eggBlocks.size()) + ")" : Lang.t("Schaden", "Damage");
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
				if (isOwn(b) && on(SlayerOptions.BH_HIGHLIGHT)) {
					Gizmos.cuboid(box, GizmoStyle.fill(0x3022D3EE)).setAlwaysOnTop();
					Gizmos.cuboid(box, GizmoStyle.stroke(C_HIGHLIGHT, 1.5f)).setAlwaysOnTop();
				}
				if (on(SlayerOptions.BH_HITBOX)) Gizmos.cuboid(box, GizmoStyle.stroke(C_HITBOX, 2.5f));
			}
			if (on(SlayerOptions.BH_HITBOX)) {
				for (Map.Entry<Integer, Integer> e : extraTargets.entrySet()) {
					Entity t = mc.level.getEntity(e.getKey());
					if (t != null) Gizmos.cuboid(lerpBox(t, partial), GizmoStyle.stroke(e.getValue(), 2f)).setAlwaysOnTop();
				}
			}
			if (possessedTarget >= 0 && on(SlayerOptions.SVEN_POSSESSED)) {
				if (!on(SlayerOptions.BH_HITBOX)) {
					for (Map.Entry<Integer, Integer> e : extraTargets.entrySet()) {
						Entity w = e.getValue() == C_BAD ? mc.level.getEntity(e.getKey()) : null;
						if (w != null) Gizmos.cuboid(lerpBox(w, partial), GizmoStyle.stroke(C_BAD, 2f)).setAlwaysOnTop();
					}
				}
				Entity t = mc.level.getEntity(possessedTarget);
				if (t != null) {
					AABB box = lerpBox(t, partial).inflate(0.1);
					Gizmos.cuboid(box, GizmoStyle.strokeAndFill(C_GOOD, 4f, 0x554ADE80)).setAlwaysOnTop();
					Gizmos.billboardText(Lang.t("TÖTEN", "KILL"), box.getCenter().add(0, 1.4, 0),
							TextGizmo.Style.forColorAndCentered(C_GOOD).withScale(1.4f)).setAlwaysOnTop();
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
		if (name.contains("Inferno Demonlord")) return Type.INFERNO;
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
				+ (mob.isPassenger() ? " (reitet " + mob.getVehicle().getClass().getSimpleName() + ")" : "") : "nicht gefunden")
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
			s.append(" ").append(Math.round(e.distanceTo(center))).append("m");
			near.add(s.toString());
			if (near.size() >= 30) break;
		}
		if (!near.isEmpty()) debug("  In der Nähe: " + String.join(" | ", near));
		if (!beacons.isEmpty()) debug("  Beacons: " + beacons.keySet());
		if (!eggBlocks.isEmpty()) debug("  Ei-Blöcke: " + eggBlocks);
	}
}
