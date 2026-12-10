package io.github.virtualplaygroundv1.hypixelslayer.client.slayer;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Schaltet die Geräusche von Slayer-Bossen und Mini-Bossen stumm (Einstellungen unter Sounds).
 * Hypixel benutzt normale Minecraft-Geräusche (z. B. Ghast beim Inferno Demonlord). Damit nicht alle Ghasts stumm sind,
 * wird nur stummgeschaltet, was direkt an einem erkannten Boss bzw. Mini-Boss abgespielt wird.
 * Erkennung über die Namensschilder (Rüstungsständer) über den Mobs.
 */
public final class MobSoundMuter {
	private MobSoundMuter() {}

	/** Geräusche in diesem Abstand (Blöcke) um einen stummgeschalteten Mob werden unterdrückt. */
	private static final double RADIUS = 3.0;
	private static final double RADIUS_SQ = RADIUS * RADIUS;

	/** Stummgeschaltete Mobs, alle 5 Ticks neu bestimmt. */
	private static final List<Entity> muted = new ArrayList<>();
	/** Für das Debug-Log: welcher Boss/Mini-Boss zu welchem stummen Mob gehört. */
	private static final Map<Entity, String> names = new HashMap<>();
	private static final Set<Integer> loggedTargets = new HashSet<>();
	private static final Map<String, Long> loggedSounds = new HashMap<>();
	private static int ticks = 0;

	/** Jeden Tick (alle 5 Ticks neu suchen): Namensschilder lesen und den Mob darunter merken. */
	public static void tick() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || !SlayerOptions.anyMuted()) {
			muted.clear();
			names.clear();
			return;
		}
		if (++ticks % 5 != 0) return;
		muted.clear();
		names.clear();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof ArmorStand) || !e.hasCustomName() || e.getCustomName() == null) continue;
			if (e.distanceToSqr(mc.player) > 64 * 64) continue;
			String name = Sidebar.clean(e.getCustomName().getString());
			SlayerMobs.Mob mob = SlayerMobs.boss(name);
			if (mob == null) mob = SlayerMobs.miniboss(name);
			if (mob == null || !SlayerOptions.muted(mob)) continue;
			Entity below = mobBelow(e);
			// Ohne gefundenen Mob zählt das Namensschild selbst (steht direkt über dem Mob)
			Entity boss = below != null ? below : e;
			add(boss, mob.display());
			// Reiter und Reittier gehören dazu (z. B. Primordial Jockey: Skelett auf einer Spinne)
			Entity root = boss.getRootVehicle();
			if (root != boss && !(root instanceof ArmorStand)) add(root, mob.display());
			for (Entity p : root.getIndirectPassengers()) {
				if (!(p instanceof ArmorStand) && p != mc.player) add(p, mob.display());
			}
			if (debug() && loggedTargets.add(boss.getId())) {
				HypixelSlayer.LOGGER.info("[Ton] Stumm: {} → {}", mob.display(),
						below != null ? below.getClass().getSimpleName() : "nur Namensschild (kein Mob darunter gefunden)");
			}
			// Tarantula: die kleinen Spinnen, die der Boss spawnt, haben kein Namensschild → alle Spinnen in Boss-Nähe
			if (mob.key().equals("tarantula")) {
				for (Entity s : mc.level.getEntities(boss, boss.getBoundingBox().inflate(SPIDER_RANGE))) {
					if (s instanceof Spider && s.distanceToSqr(boss) < SPIDER_RANGE * SPIDER_RANGE) add(s, mob.display());
				}
			}
		}
	}

	private static void add(Entity e, String name) {
		if (names.putIfAbsent(e, name) == null) muted.add(e);
	}

	/** So nah (Blöcke) am Tarantula-Boss gelten Spinnen als seine kleinen Spinnen (wie bei der Boss-Hilfe). */
	private static final double SPIDER_RANGE = 10;

	/** Nächster lebender Mob (kein Rüstungsständer) direkt unter dem Namensschild. */
	public static Entity mobBelow(Entity stand) {
		AABB box = new AABB(stand.getX() - 1.5, stand.getY() - 4.5, stand.getZ() - 1.5, stand.getX() + 1.5, stand.getY() + 0.5, stand.getZ() + 1.5);
		Entity best = null;
		double bestDist = Double.MAX_VALUE;
		for (Entity e : stand.level().getEntities(stand, box)) {
			if (!(e instanceof LivingEntity) || e instanceof ArmorStand || e == Minecraft.getInstance().player) continue;
			double dx = e.getX() - stand.getX(), dz = e.getZ() - stand.getZ();
			double d = dx * dx + dz * dz;
			if (d < bestDist) {
				bestDist = d;
				best = e;
			}
		}
		return best;
	}

	/** true, wenn dieses Geräusch von einem stummgeschalteten Boss oder Mini-Boss kommt. */
	public static boolean shouldMute(SoundInstance sound) {
		if (muted.isEmpty() || sound.isRelative()) return false;
		double x = sound.getX(), y = sound.getY(), z = sound.getZ();
		Entity nearest = null;
		double nearestSq = Double.MAX_VALUE;
		for (Entity e : muted) {
			if (e.isRemoved()) continue;
			// Abstand zur Mitte des Mobs (große Bosse wie der Voidgloom sind über 3 Blöcke hoch)
			double dx = x - e.getX(), dy = y - (e.getY() + e.getBbHeight() / 2), dz = z - e.getZ();
			double reach = RADIUS + e.getBbHeight() / 2;
			if (dx * dx + dz * dz <= RADIUS_SQ && dy * dy <= reach * reach) return true;
			double d = dx * dx + dy * dy + dz * dz;
			if (d < nearestSq) {
				nearestSq = d;
				nearest = e;
			}
		}
		// Debug: Geräusche in der Nähe eines stummen Mobs, die trotzdem laufen (höchstens 1× pro Sekunde je Geräusch)
		if (nearest != null && nearestSq < 16 * 16 && debug()) {
			String id = sound.getIdentifier().toString();
			long now = System.currentTimeMillis();
			Long last = loggedSounds.get(id);
			if (last == null || now - last > 1000) {
				loggedSounds.put(id, now);
				HypixelSlayer.LOGGER.info("[Ton] Nicht stumm: {} ({}, {} m von {} / {})", id, sound.getSource(),
						String.format(java.util.Locale.GERMAN, "%.1f", Math.sqrt(nearestSq)), names.get(nearest), nearest.getClass().getSimpleName());
			}
		}
		return false;
	}

	private static boolean debug() {
		return SlayerConfig.get(SlayerOptions.DEBUG);
	}
}
