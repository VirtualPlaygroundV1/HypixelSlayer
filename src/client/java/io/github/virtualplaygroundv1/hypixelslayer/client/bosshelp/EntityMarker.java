package io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp;

import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.MobSoundMuter;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.Sidebar;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerMobs;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;

import java.util.HashMap;
import java.util.Map;

/**
 * Markiert Mobs mit einer Farbe: Umrandung (Minecrafts Leucht-Umriss, durch Wände sichtbar) und/oder eingefärbtes Modell.
 * Eigener Boss und besetzter Chief kommen aus der {@link BossHelper}, Mini-Bosse werden hier über ihr Namensschild gesucht.
 * Gezeichnet wird über die Mixins EntityRendererMixin (Umriss) und LivingEntityRendererMixin (Einfärben).
 */
public final class EntityMarker {
	private EntityMarker() {}

	public static final int GREEN = 0xFF4ADE80;
	public static final int RED = 0xFFFF4D5E;

	/** Markierungen der Boss-Hilfe (eigener Boss, Chiefs), jeden Tick neu. */
	private static Map<Integer, Integer> bossMarks = new HashMap<>();
	/** Markierte Mini-Bosse, alle 5 Ticks neu gesucht. */
	private static final Map<Integer, Integer> minibossMarks = new HashMap<>();
	private static int ticks = 0;

	static void setBossMarks(Map<Integer, Integer> marks) {
		bossMarks = marks;
	}

	/** Ausgeblendete Mobs (Sven T5: die drei falschen Chiefs), 1 = durchsichtig, 2 = unsichtbar. */
	private static Map<Integer, Integer> hidden = new HashMap<>();

	static void setHidden(Map<Integer, Integer> h) {
		hidden = h;
	}

	/** 0 = normal, 1 = durchsichtig, 2 = unsichtbar. */
	public static int hideMode(Entity e) {
		Integer m = hidden.get(e.getId());
		return m == null ? 0 : m;
	}

	public static void tick() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || !SlayerConfig.get(SlayerOptions.BH_MINIBOSS)) {
			minibossMarks.clear();
			return;
		}
		if (++ticks % 5 != 0) return;
		minibossMarks.clear();
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof ArmorStand) || !e.hasCustomName() || e.getCustomName() == null) continue;
			if (e.distanceToSqr(mc.player) > 48 * 48) continue;
			if (SlayerMobs.miniboss(Sidebar.clean(e.getCustomName().getString())) == null) continue;
			Entity mob = MobSoundMuter.mobBelow(e);
			if (mob == null) continue;
			minibossMarks.put(mob.getId(), GREEN);
			// Reiter und Reittier zusammen (Primordial Jockey: Skelett auf Spinne)
			Entity root = mob.getRootVehicle();
			if (!(root instanceof ArmorStand)) minibossMarks.put(root.getId(), GREEN);
			for (Entity p : root.getIndirectPassengers()) {
				if (!(p instanceof ArmorStand) && p != mc.player) minibossMarks.put(p.getId(), GREEN);
			}
		}
	}

	/** Farbe dieses Mobs (ARGB) oder 0 = nicht markiert. */
	public static int color(Entity e) {
		Integer c = bossMarks.get(e.getId());
		if (c == null) c = minibossMarks.get(e.getId());
		return c == null ? 0 : c;
	}

	/** Umriss zeichnen? (Markierung "Umrandung" oder "Beides") */
	public static boolean outline() {
		return SlayerConfig.choice(SlayerOptions.BH_MARK_STYLE) != 1;
	}

	/** Modell einfärben? (Markierung "Gefüllt" oder "Beides") */
	public static boolean fill() {
		return SlayerConfig.choice(SlayerOptions.BH_MARK_STYLE) != 0;
	}
}
