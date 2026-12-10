package io.github.virtualplaygroundv1.hypixelslayer.client.slayer;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.AlertHud;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Buff-Erinnerung: liest die Restzeit von God Potion, Booster Cookie und Wisp's Ice-Flavored Water aus der Tab-Liste
 * (Fußtext "Active Effects" / "Cookie Buff" und die Einträge der Tab-Liste) und warnt vor dem Ablauf und beim Ablauf.
 */
public final class BuffTracker {
	private BuffTracker() {}

	private static final class Buff {
		final String name;
		final SlayerConfig.Option option;
		final String[] keys;
		long expiresAt = -1;
		boolean warnedEarly, warnedExpired;

		Buff(String name, SlayerConfig.Option option, String... keys) {
			this.name = name;
			this.option = option;
			this.keys = keys;
		}
	}

	private static final List<Buff> BUFFS = List.of(
			new Buff("God Potion", SlayerOptions.BUFF_GOD, "god potion"),
			new Buff("Booster Cookie", SlayerOptions.BUFF_COOKIE, "cookie buff", "booster cookie"),
			new Buff("Wisp's Ice-Flavored Water", SlayerOptions.BUFF_WISP, "ice-flavored water"),
			new Buff("Gummy Polar Bear", SlayerOptions.BUFF_GUMMY, "smoldering polarization", "gummy", "gummi"));

	/** "3d 4h 12m", "12 Hours", "1 Day", "59 Minutes", "30s" … */
	private static final Pattern PART = Pattern.compile("(\\d+)\\s*(months?|days?|d|hours?|hrs?|h|minutes?|mins?|m|seconds?|secs?|s)(?![a-z])",
			Pattern.CASE_INSENSITIVE);
	/** "12:34" oder "1:02:03" */
	private static final Pattern CLOCK = Pattern.compile("(?<![\\d:])(\\d{1,4}):(\\d{2})(?::(\\d{2}))?(?![\\d:])");

	private static volatile String footer = "";
	private static String lastLoggedFooter = "";
	private static long lastFooterLog = 0;
	private static int ticks = 0;

	// ------------------------------------------------------------------ Trank geworfen/getrunken + Menü "/effects"
	// Gemessen 2026-12-10: Wisp's Ice-Flavored Water steht NICHT im Tab-Fußtext (dort nur God Potion, Anzahl der übrigen
	// Effekte, ein einzelner Effekt und der Cookie). Daher: Chat "BUFF! You splashed yourself with X!" startet den Buff mit
	// der gelernten Dauer; die echte Restzeit kommt aus dem Menü "Active Effects" (/effects) und lernt die Dauer.

	private static final java.nio.file.Path FILE = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
			.resolve("hypixelslayer_buffs.properties");
	private static final java.util.Properties learned = new java.util.Properties();
	private static final java.util.Map<String, Long> splashedAt = new java.util.HashMap<>();
	private static boolean learnedLoaded = false;

	private static void loadLearned() {
		if (learnedLoaded) return;
		learnedLoaded = true;
		try (var in = java.nio.file.Files.newInputStream(FILE)) {
			learned.load(in);
		} catch (Exception ignored) {}
	}

	private static void saveLearned() {
		try (var out = java.nio.file.Files.newOutputStream(FILE)) {
			learned.store(out, "Hypixel Slayer: gelernte Buff-Dauern in ms");
		} catch (Exception ignored) {}
	}

	private static String key(Buff b) {
		return b.name.replaceAll("[^A-Za-z]", "");
	}

	/** Chat: "BUFF! You splashed yourself with Wisp's Ice-Flavored Water I!" bzw. "You drank …". */
	public static void onChat(Component message, boolean overlay) {
		if (overlay) return;
		String text = Sidebar.clean(message.getString());
		String low = text.toLowerCase(Locale.ROOT);
		// Debug: jede Chatzeile zum Gummy Bear mitschreiben (genaue Meldung beim Essen noch nicht gemessen)
		if (debug() && (low.contains("gummy") || low.contains("gummi") || low.contains("polarization"))) HypixelSlayer.LOGGER.info("[Buffs] Chat: {}", text);
		if (!low.contains("splashed yourself with") && !low.contains("you drank") && !low.contains("you consumed")
				&& !low.contains("you ate") && !low.contains("you used") && !low.contains("buff!")) return;
		loadLearned();
		long now = System.currentTimeMillis();
		for (Buff b : BUFFS) {
			boolean hit = false;
			for (String k : b.keys) hit |= low.contains(k);
			if (!hit) continue;
			splashedAt.put(b.name, now);
			String ms = learned.getProperty(key(b));
			if (ms != null) {
				b.expiresAt = now + Long.parseLong(ms);
				b.warnedEarly = false;
				b.warnedExpired = false;
			}
			if (debug()) HypixelSlayer.LOGGER.info("[Buffs] {} aktiviert, gelernte Dauer: {}", b.name,
					ms != null ? format(Long.parseLong(ms)) : "noch unbekannt (einmal /effects öffnen)");
		}
	}

	/** Menü "Active Effects" (/effects): Restzeit der Buffs aus den Item-Texten lesen. */
	public static void onEffectsMenu(Minecraft mc, net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen) {
		if (mc.player == null) return;
		loadLearned();
		long now = System.currentTimeMillis();
		for (net.minecraft.world.inventory.Slot slot : screen.getMenu().slots) {
			if (slot.container == mc.player.getInventory()) continue;
			net.minecraft.world.item.ItemStack stack = slot.getItem();
			if (stack.isEmpty()) continue;
			String name = Sidebar.clean(stack.getHoverName().getString()).toLowerCase(Locale.ROOT);
			for (Buff b : BUFFS) {
				boolean hit = false;
				for (String k : b.keys) hit |= name.contains(k);
				if (!hit) continue;
				long ms = 0;
				List<String> lore = RngMeter.loreLines(stack);
				for (String l : lore) {
					String ll = l.toLowerCase(Locale.ROOT);
					if (ll.contains("remaining") || ll.contains("duration") || ll.contains("time left") || ll.contains("expires")) {
						ms = duration(l);
						if (ms > 0) break;
					}
				}
				if (ms <= 0) for (String l : lore) if ((ms = duration(l)) > 0) break;
				if (ms <= 0) continue;
				long newExpiry = now + ms;
				if (b.expiresAt < 0 || Math.abs(newExpiry - b.expiresAt) > 60_000) {
					if (b.expiresAt < 0 || newExpiry - b.expiresAt > 60_000) {
						b.warnedEarly = false;
						b.warnedExpired = false;
					}
					if (debug()) HypixelSlayer.LOGGER.info("[Buffs] /effects: {} noch {}", b.name, format(ms));
				}
				b.expiresAt = newExpiry;
				// Volle Dauer lernen: kurz nach dem Werfen/Trinken gesehen → Restzeit + vergangene Zeit
				Long at = splashedAt.remove(b.name);
				if (at != null && now - at < 10 * 60_000L) {
					long full = Math.round((ms + (now - at)) / 1000.0) * 1000L;
					learned.setProperty(key(b), String.valueOf(full));
					saveLearned();
					if (debug()) HypixelSlayer.LOGGER.info("[Buffs] Dauer gelernt: {} = {}", b.name, format(full));
				}
			}
		}
	}

	/** Vom Mixin: Hypixel hat den Fußtext der Tab-Liste geschickt. */
	public static void onFooter(Component c) {
		footer = c == null ? "" : Sidebar.cleanKeepLines(c.getString());
	}

	public static void tick() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.getConnection() == null || ++ticks % 20 != 0) return;
		if (!SlayerConfig.get(SlayerOptions.BUFF_ALERT)) return;
		long now = System.currentTimeMillis();

		List<String> lines = new ArrayList<>();
		for (String l : footer.split("\\R")) if (!l.isBlank()) lines.add(l.trim());
		for (PlayerInfo info : mc.getConnection().getListedOnlinePlayers()) {
			Component name = info.getTabListDisplayName();
			if (name != null) {
				String s = Sidebar.clean(name.getString()).trim();
				if (!s.isEmpty()) lines.add(s);
			}
		}
		debugFooter(now);

		for (Buff b : BUFFS) read(b, lines, now);

		boolean allowed = !SlayerConfig.get(SlayerOptions.BUFF_ONLY_SLAYER) || SlayerTracker.questVisible();
		if (!allowed) return;
		long warnMs = SlayerConfig.getInt(SlayerOptions.BUFF_WARN_MINUTES) * 60_000L;
		for (Buff b : BUFFS) {
			if (b.expiresAt < 0 || !SlayerConfig.get(b.option)) continue;
			long left = b.expiresAt - now;
			if (left <= 0 && !b.warnedExpired) {
				b.warnedExpired = true;
				b.warnedEarly = true;
				b.expiresAt = -1;
				alert(Lang.t(b.name + " abgelaufen!", b.name + " expired!"), Lang.t("Neu aktivieren", "Activate it again"));
			} else if (left > 0 && left <= warnMs && !b.warnedEarly) {
				b.warnedEarly = true;
				String rest = Lang.t("noch ", "") + format(left) + Lang.t("", " left");
				alert(Lang.t(b.name + " läuft ab", b.name + " running out"), rest);
			}
		}
	}

	/** Restzeit dieses Buffs in den Zeilen suchen (gleiche Zeile oder die Zeile darunter, z. B. "Duration: 3d 4h"). */
	private static void read(Buff b, List<String> lines, long now) {
		for (int i = 0; i < lines.size(); i++) {
			String low = lines.get(i).toLowerCase(Locale.ROOT);
			boolean hit = false;
			for (String k : b.keys) hit |= low.contains(k);
			if (!hit) continue;
			if (low.contains("not active") || low.contains("inactive")) {
				b.expiresAt = -1;
				return;
			}
			long ms = duration(lines.get(i));
			if (ms <= 0 && i + 1 < lines.size()) {
				String next = lines.get(i + 1).toLowerCase(Locale.ROOT);
				if (next.contains("not active") || next.contains("inactive")) {
					b.expiresAt = -1;
					return;
				}
				ms = duration(lines.get(i + 1));
			}
			if (ms <= 0) continue;
			long newExpiry = now + ms;
			// Neu getrunken/gegessen (deutlich mehr Zeit als erwartet) → Erinnerungen zurücksetzen
			if (b.expiresAt < 0 || newExpiry - b.expiresAt > 60_000) {
				b.warnedEarly = false;
				b.warnedExpired = false;
				if (debug()) HypixelSlayer.LOGGER.info("[Buffs] {}: noch {}", b.name, format(ms));
			}
			b.expiresAt = newExpiry;
			return;
		}
	}

	static long duration(String s) {
		long ms = 0;
		Matcher m = PART.matcher(s);
		while (m.find()) {
			long n = Long.parseLong(m.group(1));
			String unit = m.group(2).toLowerCase(Locale.ROOT);
			char u = unit.startsWith("mo") ? 'M' : unit.charAt(0);
			ms += switch (u) {
				case 'M' -> n * 30L * 86_400_000L;
				case 'd' -> n * 86_400_000L;
				case 'h' -> n * 3_600_000L;
				case 'm' -> n * 60_000L;
				default -> n * 1000L;
			};
		}
		if (ms > 0) return ms;
		Matcher c = CLOCK.matcher(s);
		if (c.find()) {
			long a = Long.parseLong(c.group(1)), b = Long.parseLong(c.group(2));
			return c.group(3) != null ? (a * 3600 + b * 60 + Long.parseLong(c.group(3))) * 1000L : (a * 60 + b) * 1000L;
		}
		return 0;
	}

	private static String format(long ms) {
		long min = Math.max(1, Math.round(ms / 60_000.0));
		if (min < 60) return min + " Min";
		long h = min / 60;
		return h < 48 ? h + " h " + (min % 60) + " Min" : (h / 24) + Lang.t(" Tage", " days");
	}

	private static void alert(String title, String sub) {
		AlertHud.showImportant(title, sub, SlayerOptions.alertColor(SlayerOptions.BUFF_COLOR, AlertHud.COLOR_SPAWN_SOON));
		SlayerTracker.chat(Component.literal(title + " (" + sub + ")").withStyle(ChatFormatting.GOLD));
		if (SlayerConfig.get(SlayerOptions.SOUND_BUFF)) {
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL, 0.8f));
		}
		if (debug()) HypixelSlayer.LOGGER.info("[Buffs] Meldung: {} – {}", title, sub);
	}

	/** Debug: Fußtext der Tab-Liste ins Log, höchstens einmal pro Minute (damit die Zeilen nachgemessen werden können). */
	private static void debugFooter(long now) {
		if (!debug() || now - lastFooterLog < 60_000) return;
		String f = footer.replace("\n", " | ");
		if (f.equals(lastLoggedFooter)) return;
		lastFooterLog = now;
		lastLoggedFooter = f;
		HypixelSlayer.LOGGER.info("[Buffs] Tab-Fußtext: {}", f);
	}

	private static boolean debug() {
		return SlayerConfig.get(SlayerOptions.DEBUG);
	}
}
