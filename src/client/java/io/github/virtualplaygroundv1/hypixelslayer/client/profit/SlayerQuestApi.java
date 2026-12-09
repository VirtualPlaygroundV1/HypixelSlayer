/*
 * Portiert aus SkyHanni (at.hannibal2.skyhanni.data.SlayerApi, features.slayer.SlayerType),
 * https://github.com/hannibal2/SkyHanni
 * Original code: SkyHanni (https://github.com/SkyHanniStudios/SkyHanni), (c) the SkyHanni contributors, LGPL-2.1.
 * Translated from Kotlin to Java and modified for Hypixel Slayer (2026). This file is licensed under LGPL-2.1.
 */
package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.Sidebar;

import java.util.List;
import java.util.Set;

/**
 * Was der Profit-Tracker über die Slayer-Quest wissen muss:
 * aktuelle Kategorie ("Revenant Horror V"), Zeitpunkt des Quest-Starts, abgeschlossene Quests und ob man im passenden Gebiet ist.
 */
public final class SlayerQuestApi {
	private SlayerQuestApi() {}

	public enum SlayerType {
		REVENANT("Revenant Horror", "Atoned Horror"),
		TARANTULA("Tarantula Broodfather", "Conjoined Brood"),
		SVEN("Sven Packmaster"),
		VOID("Voidgloom Seraph"),
		INFERNO("Inferno Demonlord"),
		VAMPIRE("Bloodfiend");

		public final String displayName;
		private final String[] otherNames;

		SlayerType(String displayName, String... otherNames) {
			this.displayName = displayName;
			this.otherNames = otherNames;
		}

		static SlayerType getByName(String name) {
			for (SlayerType t : values()) {
				if (name.contains(t.displayName)) return t;
				for (String other : t.otherNames) if (name.contains(other)) return t;
			}
			return null;
		}
	}

	/** Zeitpunkt der letzten Nachricht "SLAYER QUEST STARTED!" (System.currentTimeMillis). */
	public static long questStartTime = 0;
	/** z. B. "Revenant Horror V", leer = keine Quest. */
	public static String latestCategory = "";
	public static SlayerType activeType = null;
	public static boolean isInCorrectArea = false;
	private static SlayerType currentAreaType = null;
	private static String lastArea = "";

	public static boolean hasActiveQuest() {
		return !latestCategory.isEmpty();
	}

	public static void onChat(String cleanMessage) {
		String trimmed = cleanMessage.trim();
		if (trimmed.equals("SLAYER QUEST STARTED!")) {
			questStartTime = System.currentTimeMillis();
		} else if (trimmed.equals("SLAYER QUEST COMPLETE!")) {
			SlayerProfitTracker.onSlayerQuestComplete();
		}
	}

	/** Jeden Tick: Seitenleiste auswerten (SkyHanni: bei jeder Scoreboard-Änderung). */
	public static void tick() {
		List<String> lines = Sidebar.lines();
		updateArea(lines);

		String category = "";
		SlayerType type = null;
		int start = -1;
		for (int i = 0; i < lines.size(); i++) {
			if (lines.get(i).equals("Slayer Quest")) {
				start = i;
				break;
			}
		}
		if (start >= 0) {
			for (int i = start; i < lines.size(); i++) {
				SlayerType t = SlayerType.getByName(lines.get(i));
				if (t != null) {
					category = lines.get(i);
					type = t;
					break;
				}
			}
		}
		activeType = type;
		if (!category.equals(latestCategory)) {
			String old = latestCategory;
			latestCategory = category;
			debug("SlayerApi: " + old + " -> " + category);
			SlayerProfitTracker.onSlayerChange(category);
		}
		isInCorrectArea = currentAreaType != null && currentAreaType == activeType;
	}

	// ------------------------------------------------------------------ Gebiet

	private static final Set<String> END_AREAS = Set.of("The End", "Dragon's Nest", "Void Sepulture", "Zealot Bruiser Hideout", "Void Slate");

	/** Alle Gebietsnamen, die für einen Slayer zählen (SkyHanni checkTypeForCurrentArea). */
	private static final Set<String> KNOWN_AREAS = Set.of(
			"Graveyard", "Revenant Cave", "Crypts",
			"Spider Mound", "Arachne's Burrow", "Arachne's Sanctuary", "Burning Desert",
			"Ruins", "Howling Cave", "Soul Cave", "Spirit Cave", "Restless Cave",
			"Void Sepulture", "Zealot Bruiser Hideout", "Dragon's Nest", "The End", "Void Slate",
			"Stronghold", "The Wasteland", "Smoldering Tomb",
			"Stillgore Château", "Oubliette");

	private static long lastSidebarDump = 0;

	/**
	 * Gebiet aus der Seitenleiste; SkyHanni nutzt dafür ein eigenes Positions-Netz mit denselben Namen.
	 * Vor dem Namen steht bei Hypixel ein Symbol ("⏣", "ф" oder ein Zeichen aus Hypixels eigener Schrift),
	 * daher wird nur der Name am Zeilenende verglichen.
	 */
	private static void updateArea(List<String> lines) {
		String area = "";
		for (String line : lines) {
			String name = line.replaceFirst("^[^\\p{L}]+", "").trim();
			if (KNOWN_AREAS.contains(name)) {
				area = name;
				break;
			}
		}
		if (!area.equals(lastArea)) {
			lastArea = area;
			debug("SlayerApi: Gebiet '" + area + "'");
		}
		// Quest läuft, aber kein Gebiet erkannt: Seitenleiste ins Log (höchstens alle 30 s)
		if (area.isEmpty() && hasActiveQuest() && System.currentTimeMillis() - lastSidebarDump > 30_000) {
			lastSidebarDump = System.currentTimeMillis();
			debug("Kein Slayer-Gebiet erkannt. Seitenleiste: " + String.join(" | ", lines));
		}
		currentAreaType = typeForArea(area);
	}

	private static SlayerType typeForArea(String area) {
		switch (area) {
			case "Graveyard":
				return SlayerConfig.get(SlayerOptions.PROFIT_REVENANT_GRAVEYARD) ? SlayerType.REVENANT : null;
			case "Revenant Cave", "Crypts":
				return SlayerType.REVENANT;
			case "Spider Mound", "Arachne's Burrow", "Arachne's Sanctuary", "Burning Desert":
				return SlayerType.TARANTULA;
			// Restless Cave = neue Wolfshöhle auf Moonglade (SkyBlock 0.28, Dez. 2026)
			case "Ruins", "Howling Cave", "Soul Cave", "Spirit Cave", "Restless Cave":
				return SlayerType.SVEN;
			case "Void Sepulture", "Zealot Bruiser Hideout":
				return SlayerType.VOID;
			case "Dragon's Nest":
				return SlayerConfig.get(SlayerOptions.PROFIT_VOIDGLOOM_NEST) ? SlayerType.VOID : null;
			case "Stronghold", "The Wasteland", "Smoldering Tomb":
				return SlayerType.INFERNO;
			case "Stillgore Château", "Oubliette":
				return SlayerType.VAMPIRE;
			default:
				// Restliches End (SkyHanni: "kein Gebiet" auf der End-Insel)
				if (END_AREAS.contains(area) && SlayerConfig.get(SlayerOptions.PROFIT_VOIDGLOOM_EVERYWHERE)) return SlayerType.VOID;
				return null;
		}
	}

	/** Debug-Ausgabe für Klassen außerhalb des Pakets. */
	public static void debugPublic(String message) {
		debug(message);
	}

	static void debug(String message) {
		if (SlayerConfig.get(SlayerOptions.DEBUG)) HypixelSlayer.LOGGER.info("[Profit] {}", message);
	}
}
