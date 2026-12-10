package io.github.virtualplaygroundv1.hypixelslayer.client.config;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Alle Einstellungen der Mod. Gespeichert in .minecraft/config/hypixelslayer.json.
 */
public final class SlayerConfig {
	private SlayerConfig() {}

	/**
	 * Eine Einstellung. Ohne Beschriftungen wird sie als Ein/Aus-Schalter angezeigt, mit offLabel/onLabel
	 * als Auswahl zwischen zwei Möglichkeiten (false = offLabel, true = onLabel).
	 * Mit parent ist sie eine Unter-Einstellung: eingerückt und ausgegraut, solange parent aus ist.
	 */
	public record Option(String key, String category, String section, String name, String description, boolean defaultValue,
						 String offLabel, String onLabel, Option parent,
						 String nameEn, String descriptionEn, String offLabelEn, String onLabelEn,
						 int min, int max, int defaultNumber, List<String> choices, List<String> choicesEn) {
		public Option(String key, String category, String section, String name, String description, boolean defaultValue,
					  String offLabel, String onLabel, Option parent) {
			this(key, category, section, name, description, defaultValue, offLabel, onLabel, parent, null, null, null, null, 0, 0, 0, null, null);
		}

		public Option(String key, String category, String section, String name, String description, boolean defaultValue) {
			this(key, category, section, name, description, defaultValue, null, null, null);
		}

		public Option(String key, String category, String section, String name, String description, boolean defaultValue,
					  String offLabel, String onLabel) {
			this(key, category, section, name, description, defaultValue, offLabel, onLabel, null);
		}

		/** Unter-Einstellung von parent (Ein/Aus-Schalter). */
		public Option(Option parent, String key, String name, String description, boolean defaultValue) {
			this(key, parent.category(), parent.section(), name, description, defaultValue, null, null, parent);
		}

		/** Zahl mit − / + (z. B. AFK-Timer). */
		public static Option number(Option parent, String key, String name, String description, int defaultNumber, int min, int max) {
			return new Option(key, parent.category(), parent.section(), name, description, false, null, null, parent,
					null, null, null, null, min, max, defaultNumber, null, null);
		}

		/** Auswahl aus mehreren Möglichkeiten (Wert = Index in choices, gespeichert wie eine Zahl). parent darf null sein. */
		public static Option select(String key, String category, String section, Option parent, String name, String description,
									int defaultIndex, String... choices) {
			return new Option(key, category, section, name, description, false, null, null, parent,
					null, null, null, null, 0, choices.length - 1, defaultIndex, List.of(choices), null);
		}

		/** Auswahl als Unter-Einstellung von parent. */
		public static Option select(Option parent, String key, String name, String description, int defaultIndex, String... choices) {
			return select(key, parent.category(), parent.section(), parent, name, description, defaultIndex, choices);
		}

		/** Englische Namen der Auswahl-Möglichkeiten. */
		public Option choicesEn(String... en) {
			return new Option(key, category, section, name, description, defaultValue, offLabel, onLabel, parent,
					nameEn, descriptionEn, offLabelEn, onLabelEn, min, max, defaultNumber, choices, List.of(en));
		}

		/** Englischer Name und Beschreibung. */
		public Option en(String nameEn, String descriptionEn) {
			return new Option(key, category, section, name, description, defaultValue, offLabel, onLabel, parent,
					nameEn, descriptionEn, offLabelEn, onLabelEn, min, max, defaultNumber, choices, choicesEn);
		}

		/** Englische Texte inklusive der beiden Auswahl-Beschriftungen. */
		public Option en(String nameEn, String descriptionEn, String offEn, String onEn) {
			return new Option(key, category, section, name, description, defaultValue, offLabel, onLabel, parent,
					nameEn, descriptionEn, offEn, onEn, min, max, defaultNumber, choices, choicesEn);
		}

		public String displayName() {
			return Lang.german() || nameEn == null ? name : nameEn;
		}

		public String displayDescription() {
			return Lang.german() || descriptionEn == null ? description : descriptionEn;
		}

		public String displayOff() {
			return Lang.german() || offLabelEn == null ? offLabel : offLabelEn;
		}

		public String displayOn() {
			return Lang.german() || onLabelEn == null ? onLabel : onLabelEn;
		}

		public boolean isNumber() {
			return max > min && choices == null;
		}

		public boolean isSelect() {
			return choices != null;
		}

		/** Beschriftung der Möglichkeit i in der Spielsprache. */
		public String displayChoice(int i) {
			List<String> list = Lang.german() || choicesEn == null ? choices : choicesEn;
			return list.get(Math.max(0, Math.min(list.size() - 1, i)));
		}

		public boolean isChoice() {
			return offLabel != null && onLabel != null;
		}

		/** false, wenn die übergeordnete Einstellung ausgeschaltet ist. */
		public boolean parentEnabled() {
			// Auswahl als übergeordnete Einstellung (z. B. "Aus / Nur Chat / …"): an, sobald nicht "Aus" gewählt ist
			boolean on = parent != null && (parent.isSelect() ? SlayerConfig.choice(parent) > 0 : SlayerConfig.get(parent));
			return parent == null || (on && parent.parentEnabled());
		}
	}

	/** An und (falls Unter-Einstellung) die übergeordnete Einstellung ebenfalls an. */
	public static boolean active(Option option) {
		return get(option) && option.parentEnabled();
	}

	/** Gewählter Index einer Auswahl-Einstellung. */
	public static int choice(Option option) {
		return getInt(option);
	}

	public static final List<String> CATEGORIES = SlayerOptions.CATEGORIES;
	public static final List<Option> OPTIONS = SlayerOptions.ALL;

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("hypixelslayer.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Map<String, Boolean> VALUES = new LinkedHashMap<>();
	/** Zahlenwerte, z. B. Position und Größe der Overlays (Schlüssel wie "hud_x"). */
	private static final Map<String, Double> NUMBERS = new LinkedHashMap<>();

	public static boolean get(Option option) {
		return VALUES.getOrDefault(option.key(), option.defaultValue());
	}

	public static void set(Option option, boolean value) {
		VALUES.put(option.key(), value);
		save();
	}

	/** Wert einer Zahl-Einstellung (innerhalb von min…max). */
	public static int getInt(Option option) {
		int v = (int) Math.round(getNumber(option.key(), option.defaultNumber()));
		return Math.max(option.min(), Math.min(option.max(), v));
	}

	public static void setInt(Option option, int value) {
		NUMBERS.put(option.key(), (double) Math.max(option.min(), Math.min(option.max(), value)));
		save();
	}

	public static double getNumber(String key, double fallback) {
		return NUMBERS.getOrDefault(key, fallback);
	}

	public static boolean hasNumber(String key) {
		return NUMBERS.containsKey(key);
	}

	/** Setzt einen Zahlenwert, ohne zu speichern (z. B. während des Ziehens); danach {@link #save()} aufrufen. */
	public static void setNumber(String key, double value) {
		NUMBERS.put(key, value);
	}

	public static void removeNumber(String key) {
		NUMBERS.remove(key);
	}

	public static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader reader = Files.newBufferedReader(FILE)) {
			JsonObject json = GSON.fromJson(reader, JsonObject.class);
			if (json == null) return;
			for (Map.Entry<String, JsonElement> e : json.entrySet()) {
				if (!e.getValue().isJsonPrimitive()) continue;
				JsonPrimitive p = e.getValue().getAsJsonPrimitive();
				if (p.isBoolean()) VALUES.put(e.getKey(), p.getAsBoolean());
				else if (p.isNumber()) NUMBERS.put(e.getKey(), p.getAsDouble());
			}
			SlayerOptions.migrate(VALUES, NUMBERS);
		} catch (Exception e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht lesen, verwende Standardwerte.", FILE, e);
		}
	}

	public static void save() {
		Map<String, Object> out = new LinkedHashMap<>();
		for (Option o : OPTIONS) {
			if (o.isNumber() || o.isSelect()) continue; // stehen in NUMBERS
			out.put(o.key(), get(o));
		}
		out.putAll(NUMBERS);
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(out, writer);
			}
		} catch (IOException e) {
			HypixelSlayer.LOGGER.warn("Konnte {} nicht speichern.", FILE, e);
		}
	}
}
