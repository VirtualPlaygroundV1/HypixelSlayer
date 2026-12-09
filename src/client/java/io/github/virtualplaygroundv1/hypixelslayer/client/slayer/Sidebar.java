package io.github.virtualplaygroundv1.hypixelslayer.client.slayer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Liest die Zeilen der Scoreboard-Seitenleiste (rechts am Bildschirm) als bereinigten Text. */
public final class Sidebar {
	private Sidebar() {}

	/** Zeilen von oben nach unten, ohne Farbcodes und Emoji-Füllzeichen. */
	public static List<String> lines() {
		Minecraft mc = Minecraft.getInstance();
		List<String> result = new ArrayList<>();
		if (mc.level == null) return result;

		Scoreboard scoreboard = mc.level.getScoreboard();
		Objective objective = scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (objective == null) return result;

		List<PlayerScoreEntry> entries = new ArrayList<>(scoreboard.listPlayerScores(objective));
		entries.removeIf(PlayerScoreEntry::isHidden);
		entries.sort(Comparator.comparingInt(PlayerScoreEntry::value).reversed());

		for (PlayerScoreEntry entry : entries) {
			Component text = entry.display();
			if (text == null) {
				PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
				text = PlayerTeam.formatNameForTeam(team, entry.ownerName());
			}
			String clean = clean(text.getString());
			if (!clean.isEmpty()) result.add(clean);
		}
		return result;
	}

	/**
	 * Sichtbarer Text einer Entity: Name von Rüstungsständern bzw. Mobs oder Inhalt eines Text-Displays
	 * (Hypixel nutzt für Namensschilder beides). Zeilen bleiben erhalten; leer, wenn die Entity keinen Text hat.
	 */
	public static String entityText(net.minecraft.world.entity.Entity e) {
		if (e.getCustomName() != null) return cleanKeepLines(e.getCustomName().getString());
		if (e instanceof net.minecraft.world.entity.Display.TextDisplay td && td.textRenderState() != null) {
			return cleanKeepLines(td.textRenderState().text().getString());
		}
		return "";
	}

	/** Wie {@link #clean(String)}, aber Zeilenumbrüche bleiben erhalten (für mehrzeilige Hover-Texte). */
	public static String cleanKeepLines(String s) {
		if (s == null) return "";
		StringBuilder sb = new StringBuilder();
		for (String line : s.split("\\R")) {
			if (!sb.isEmpty()) sb.append('\n');
			sb.append(clean(line));
		}
		return sb.toString();
	}

	/** Entfernt Farbcodes, Emojis und doppelte Leerzeichen, die Hypixel zum Auffüllen verwendet. */
	public static String clean(String s) {
		if (s == null) return "";
		// Hypixel nutzt auch ungültige Codes wie §i, §j, §p als unsichtbare Füller. Minecraft blendet jedes
		// "§ + Zeichen" aus, also entfernen wir hier ebenfalls jedes Paar (ChatFormatting kennt nur gültige Codes).
		String stripped = s.replaceAll("§.?", "");
		StringBuilder sb = new StringBuilder(stripped.length());
		stripped.codePoints().forEach(cp -> {
			if (cp > 0xFFFF || cp == 0x26BD || cp == 0x200D || (cp >= 0xFE00 && cp <= 0xFE0F)) return;
			sb.appendCodePoint(cp);
		});
		return sb.toString().replaceAll("\\s+", " ").trim();
	}
}
