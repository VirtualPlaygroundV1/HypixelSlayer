package io.github.virtualplaygroundv1.hypixelslayer.client.slayer;

import java.util.List;

/**
 * Namen aller Slayer-Bosse und Slayer-Mini-Bosse, wie sie auf den Namensschildern stehen.
 * Wird für das Cocoon-Filter und das Stummschalten der Boss-Geräusche gebraucht.
 */
public final class SlayerMobs {
	private SlayerMobs() {}

	/**
	 * @param key     kurzer Schlüssel für die Einstellung (z. B. "revenant")
	 * @param display Anzeigename im Menü
	 * @param names   Teile des Namensschilds, die diesen Boss erkennen (inklusive Tier-5-Namen)
	 */
	public record Mob(String key, String display, String slayer, List<String> names) {
		public boolean matches(String plate) {
			// Groß/klein egal, Kreis-Buchstaben auch: die Dämonen stehen als "ⓆⓊⒶⓏⒾⒾ" auf dem Schild
			String up = plain(plate).toUpperCase(java.util.Locale.ROOT);
			for (String n : names) if (up.contains(n.toUpperCase(java.util.Locale.ROOT))) return true;
			return false;
		}
	}

	public static final List<Mob> BOSSES = List.of(
			new Mob("revenant", "Revenant Horror", "Revenant Horror", List.of("Revenant Horror", "Atoned Horror")),
			new Mob("tarantula", "Tarantula Broodfather", "Tarantula Broodfather", List.of("Tarantula Broodfather", "Conjoined Brood")),
			// Mit den Welpen (T1–T4) bzw. Alpha-Chiefs (T5), die der Boss ruft: "[Lv38]  ☠ Warrior Wolf 2,500/2,500❤"
			new Mob("sven", "Sven Packmaster", "Sven Packmaster", List.of("Sven Packmaster", "Packmaster Soul",
					"☠ Warrior Wolf", "☠ Ranger Wolf", "☠ Howling Wolf", "☠ Explosive Wolf")),
			new Mob("voidgloom", "Voidgloom Seraph", "Voidgloom Seraph", List.of("Voidgloom Seraph")),
			// Mit seinen Dämonen Quazii und Typhoeus
			new Mob("inferno", "Inferno Demonlord", "Inferno Demonlord", List.of("Inferno Demonlord", "Quazii", "Typhoeus")),
			new Mob("vampire", "Riftstalker Bloodfiend", "Riftstalker Bloodfiend", List.of("Bloodfiend")));

	/** Mini-Bosse, die während der Mob-Phase einer Slayer-Quest erscheinen (der Vampir-Slayer hat keine). */
	public static final List<Mob> MINIBOSSES = List.of(
			mini("Revenant Sycophant", "Revenant Horror"),
			mini("Revenant Champion", "Revenant Horror"),
			mini("Deformed Revenant", "Revenant Horror"),
			mini("Atoned Champion", "Revenant Horror"),
			mini("Atoned Revenant", "Revenant Horror"),
			mini("Tarantula Vermin", "Tarantula Broodfather"),
			mini("Tarantula Beast", "Tarantula Broodfather"),
			mini("Mutant Tarantula", "Tarantula Broodfather"),
			mini("Primordial Jockey", "Tarantula Broodfather"),
			mini("Primordial Viscount", "Tarantula Broodfather"),
			mini("Pack Enforcer", "Sven Packmaster"),
			mini("Sven Follower", "Sven Packmaster"),
			mini("Sven Alpha", "Sven Packmaster"),
			mini("Follower Soul", "Sven Packmaster"),
			mini("Primal Soul", "Sven Packmaster"),
			mini("Voidling Devotee", "Voidgloom Seraph"),
			mini("Voidling Radical", "Voidgloom Seraph"),
			mini("Voidcrazed Maniac", "Voidgloom Seraph"),
			mini("Flare Demon", "Inferno Demonlord"),
			mini("Kindleheart Demon", "Inferno Demonlord"),
			mini("Burningsoul Demon", "Inferno Demonlord"));

	/** Kreis-Buchstaben (so stehen die Inferno-Dämonen auf dem Schild) in normale Buchstaben umwandeln. */
	public static String plain(String s) {
		StringBuilder sb = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c >= 'Ⓐ' && c <= 'Ⓩ') c = (char) ('A' + (c - 'Ⓐ'));
			else if (c >= 'ⓐ' && c <= 'ⓩ') c = (char) ('a' + (c - 'ⓐ'));
			sb.append(c);
		}
		return sb.toString();
	}

	private static Mob mini(String name, String slayer) {
		return new Mob(name.toLowerCase().replace(' ', '_'), name, slayer, List.of(name));
	}

	public static Mob boss(String plate) {
		for (Mob m : BOSSES) if (m.matches(plate)) return m;
		return null;
	}

	public static Mob miniboss(String plate) {
		for (Mob m : MINIBOSSES) if (m.matches(plate)) return m;
		return null;
	}
}
