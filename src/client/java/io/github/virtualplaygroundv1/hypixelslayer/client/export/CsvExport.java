package io.github.virtualplaygroundv1.hypixelslayer.client.export;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.ItemPriceSource;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SkyblockItems;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker.Data;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker.HistorySession;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker.TrackedItem;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.UsedItemTracker;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.CocoonStats;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.KillStats;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.LuckStats;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerLevels;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * CSV-Export (/slayer export): Profit-Historie, Drops, Kill-Zeiten, Glücks-Meter und Cocoon-Bilanz als Tabellen für
 * Excel, LibreOffice oder Google Sheets. Deutsch: Semikolon und Dezimalkomma (öffnet in einem deutschen Excel direkt richtig),
 * Englisch: Komma und Dezimalpunkt. UTF-8 mit BOM, damit Excel Umlaute richtig anzeigt.
 * Jeder Export landet in einem eigenen Unterordner von config/hypixelslayer_export/.
 */
public final class CsvExport {
	private CsvExport() {}

	public static final Path ROOT = FabricLoader.getInstance().getConfigDir().resolve("hypixelslayer_export");

	/** Eine Tabelle: Kopfzeile und Zeilen. */
	private static final class Table {
		final List<String> header;
		final List<List<String>> rows = new ArrayList<>();

		Table(String... header) {
			this.header = List.of(header);
		}

		void add(Object... cells) {
			List<String> row = new ArrayList<>();
			for (Object c : cells) row.add(c == null ? "" : c.toString());
			rows.add(row);
		}
	}

	/** Exportiert alles und meldet das Ergebnis im Chat. @return der Ordner oder null bei einem Fehler */
	public static Path exportAll() {
		String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
		Path dir = ROOT.resolve(stamp);
		try {
			Files.createDirectories(dir);
			int rows = 0;
			rows += write(dir, Lang.t("sessions.csv", "sessions.csv"), sessions());
			rows += write(dir, Lang.t("drops.csv", "drops.csv"), drops());
			rows += write(dir, Lang.t("kill_zeiten.csv", "kill_times.csv"), killSummary());
			rows += write(dir, Lang.t("kill_zeiten_einzeln.csv", "kill_times_single.csv"), killSingle());
			rows += write(dir, Lang.t("zeitanalyse.csv", "time_analysis.csv"), timeAnalysis());
			rows += write(dir, Lang.t("gluecks_meter.csv", "luck_meter.csv"), luck());
			rows += write(dir, Lang.t("cocoon_bilanz.csv", "cocoon_balance.csv"), cocoons());
			rows += write(dir, Lang.t("slayer_level.csv", "slayer_levels.csv"), levels());
			rows += write(dir, Lang.t("carries.csv", "carries.csv"), carries());
			rows += write(dir, Lang.t("carry_zahlungen.csv", "carry_payments.csv"), carryPayments());
			HypixelSlayer.LOGGER.info("CSV-Export: {} Zeilen nach {}", rows, dir);

			final int total = rows;
			SlayerTracker.chat(Component.literal(Lang.t("CSV-Export fertig: 10 Dateien, " + total + " Zeilen. ",
							"CSV export done: 10 files, " + total + " rows. "))
					.withStyle(ChatFormatting.GREEN)
					.append(Component.literal(Lang.t("[Ordner öffnen]", "[Open folder]"))
							.withStyle(s -> s.withColor(ChatFormatting.AQUA).withBold(true)
									.withClickEvent(new ClickEvent.OpenFile(dir.toAbsolutePath()))
									.withHoverEvent(new HoverEvent.ShowText(Component.literal(dir.toAbsolutePath().toString()))))));
			return dir;
		} catch (IOException e) {
			HypixelSlayer.LOGGER.warn("CSV-Export fehlgeschlagen", e);
			SlayerTracker.chat(Component.literal(Lang.t("CSV-Export fehlgeschlagen: ", "CSV export failed: ") + e.getMessage())
					.withStyle(ChatFormatting.RED));
			return null;
		}
	}

	// ------------------------------------------------------------------ Tabellen

	private static List<String> types() {
		List<String> out = new ArrayList<>();
		for (SlayerLevels.Slayer s : SlayerLevels.SLAYERS) out.add(s.type());
		return out;
	}

	private static Table sessions() {
		ItemPriceSource src = SlayerProfitTracker.priceSource();
		Table t = new Table("Slayer", "Session", Lang.t("Kategorie", "Category"), "Start", Lang.t("Ende", "End"),
				Lang.t("Uptime (h)", "Uptime (h)"), Lang.t("Bosse", "Bosses"), Lang.t("Drops-Wert", "Drop value"),
				Lang.t("Spawn-Kosten", "Spawn costs"), Lang.t("Verbrauchte Items", "Used items"), "Profit",
				Lang.t("Profit pro Stunde", "Profit per hour"), Lang.t("Preisquelle", "Price source"));
		for (String type : types()) {
			for (HistorySession h : SlayerProfitTracker.history(type)) {
				Data d = h.data;
				double drops = 0, used = 0;
				for (Map.Entry<String, TrackedItem> e : d.items.entrySet()) drops += SlayerProfitTracker.itemValue(e.getKey(), e.getValue().totalAmount, src);
				for (Map.Entry<String, Long> e : d.usedItems.entrySet()) used += SlayerProfitTracker.itemValue(e.getKey(), e.getValue(), src);
				double profit = SlayerProfitTracker.profit(d, src);
				double hours = d.getTotalUptime() / 3_600_000.0;
				t.add(h.type, h.number, h.category, date(h.start), date(h.end), dec(hours, 2), d.slayerCompletedCount,
						num(drops), num(-d.slayerSpawnCost), num(used), num(profit), hours > 0 ? num(profit / hours) : "", src.sellName());
			}
		}
		return t;
	}

	private static Table drops() {
		ItemPriceSource src = SlayerProfitTracker.priceSource();
		Table t = new Table("Slayer", "Session", Lang.t("Kategorie", "Category"), "Start", "Item", "ID",
				Lang.t("Menge", "Amount"), Lang.t("Wert", "Value"), Lang.t("Art", "Type"));
		for (String type : types()) {
			for (HistorySession h : SlayerProfitTracker.history(type)) {
				for (Map.Entry<String, TrackedItem> e : h.data.items.entrySet()) {
					String name = SkyblockItems.COIN.equals(e.getKey()) ? Lang.t("Mob-Kill-Coins", "Mob kill coins") : SkyblockItems.displayName(e.getKey());
					t.add(h.type, h.number, h.category, date(h.start), name, e.getKey(), e.getValue().totalAmount,
							num(SlayerProfitTracker.itemValue(e.getKey(), e.getValue().totalAmount, src)), "Drop");
				}
				for (Map.Entry<String, Long> e : h.data.usedItems.entrySet()) {
					String name = UsedItemTracker.ITEMS.getOrDefault(e.getKey(), SkyblockItems.displayName(e.getKey()));
					t.add(h.type, h.number, h.category, date(h.start), name, e.getKey(), e.getValue(),
							num(-SlayerProfitTracker.itemValue(e.getKey(), e.getValue(), src)), Lang.t("Verbraucht", "Used"));
				}
			}
		}
		return t;
	}

	private static Table killSummary() {
		Table t = new Table(Lang.t("Kategorie", "Category"), "Kills", Lang.t("Bestzeit (s)", "Best (s)"), Lang.t("Bestzeit am", "Best on"),
				Lang.t("Ø gesamt (s)", "Avg all (s)"), Lang.t("Ø letzte (s)", "Avg recent (s)"), Lang.t("Median letzte (s)", "Median recent (s)"),
				Lang.t("Anzahl letzte", "Recent count"));
		for (String type : types()) {
			for (Map.Entry<String, KillStats.Stats> e : KillStats.forType(type)) {
				KillStats.Stats s = e.getValue();
				t.add(e.getKey(), s.count, dec(s.best, 2), date(s.bestAt), dec(s.average(), 2), dec(s.recentAverage(), 2),
						dec(s.recentMedian(), 2), s.recent.size());
			}
		}
		return t;
	}

	/** Zeitanalyse: pro analysiertem Kill die Sekunden je Phase. */
	private static Table timeAnalysis() {
		var phases = io.github.virtualplaygroundv1.hypixelslayer.client.slayer.TimeAnalysis.Phase.values();
		List<String> header = new ArrayList<>(List.of(Lang.t("Kategorie", "Category"), Lang.t("Nr. (1 = ältester)", "No. (1 = oldest)"),
				Lang.t("Kill-Zeit (s)", "Kill time (s)")));
		for (var p : phases) header.add(p.label() + " (s)");
		header.add(Lang.t("Schaden/s", "Damage/s"));
		Table t = new Table(header.toArray(new String[0]));
		for (Map.Entry<String, io.github.virtualplaygroundv1.hypixelslayer.client.slayer.TimeAnalysis.Stats> e
				: io.github.virtualplaygroundv1.hypixelslayer.client.slayer.TimeAnalysis.all().entrySet()) {
			var recent = e.getValue().recent;
			for (int i = 0; i < recent.size(); i++) {
				var f = recent.get(i);
				List<Object> row = new ArrayList<>(List.of(e.getKey(), i + 1, dec(f.total, 2)));
				for (var p : phases) row.add(dec(f.get(p), 2));
				row.add(f.dps() > 0 ? Math.round(f.dps()) : "");
				t.add(row.toArray());
			}
		}
		return t;
	}

	private static Table killSingle() {
		Table t = new Table(Lang.t("Kategorie", "Category"), Lang.t("Nr. (1 = ältester)", "No. (1 = oldest)"), Lang.t("Kill-Zeit (s)", "Kill time (s)"));
		for (String type : types()) {
			for (Map.Entry<String, KillStats.Stats> e : KillStats.forType(type)) {
				List<Double> recent = e.getValue().recent;
				for (int i = 0; i < recent.size(); i++) t.add(e.getKey(), i + 1, dec(recent.get(i), 2));
			}
		}
		return t;
	}

	private static Table luck() {
		Table t = new Table("Slayer", "Item", Lang.t("Chance (%)", "Chance (%)"), Lang.t("Ab Tier", "From tier"),
				Lang.t("Passende Bosse", "Eligible bosses"), "Drops", Lang.t("RNG-Meter-Drops", "RNG meter drops"),
				Lang.t("Erwartet", "Expected"), Lang.t("Glück (%)", "Luck (%)"), Lang.t("Seit Drop (Bosse)", "Since drop (bosses)"),
				Lang.t("Wahrscheinlichkeit so lange ohne Drop (%)", "Chance to stay dry this long (%)"));
		for (String type : types()) {
			for (LuckStats.Result r : LuckStats.results(type)) {
				double luck = r.luckPercent();
				t.add(type, r.name(), dec(r.chance(), 4), r.minTier(), r.eligible(), r.drops(), r.meterDrops(), dec(r.expected(), 3),
						// wie im Menü: unter 0,05 erwarteten Drops noch keine Aussage
						Double.isNaN(luck) || r.expected() < 0.05 ? "" : dec(luck, 1), r.sinceLast(), dec(r.dryChance() * 100, 2));
			}
		}
		return t;
	}

	private static Table cocoons() {
		Table t = new Table(Lang.t("Kategorie", "Category"), Lang.t("Bosse", "Bosses"), "Cocoons", Lang.t("Cocoon-Rate (%)", "Cocoon rate (%)"),
				Lang.t("Gespart: Coins", "Saved: coins"), Lang.t("Gespart: Zeit (h)", "Saved: time (h)"), Lang.t("Ø Mob-Phase (s)", "Avg mob phase (s)"));
		for (String type : types()) {
			for (Map.Entry<String, CocoonStats.Stats> e : CocoonStats.forType(type)) {
				CocoonStats.Stats s = e.getValue();
				double sec = s.savedSeconds();
				t.add(e.getKey(), s.bosses, s.cocoons, dec(s.rate() * 100, 2), num(s.savedCoins), sec > 0 ? dec(sec / 3600, 2) : "",
						s.averageMobPhase() > 0 ? dec(s.averageMobPhase(), 1) : "");
			}
		}
		return t;
	}

	private static Table levels() {
		Table t = new Table("Slayer", "Level", Lang.t("Max-Level", "Max level"), Lang.t("Gesamt-XP", "Total XP"),
				Lang.t("XP bis zum nächsten Level", "XP to next level"));
		for (SlayerLevels.Slayer s : SlayerLevels.SLAYERS) {
			SlayerLevels.State st = SlayerLevels.state(s.type());
			if (st.level < 0) continue;
			long total = st.totalXp(s);
			t.add(s.type(), st.level, s.maxLevel(), total >= 0 ? total : "", st.maxed(s) ? "MAX" : st.xpToNext >= 0 ? st.xpToNext : "");
		}
		return t;
	}

	private static Table carries() {
		Table t = new Table(Lang.t("Kunde", "Customer"), Lang.t("Kategorie", "Category"), Lang.t("Bestellt", "Ordered"), Lang.t("Erledigt", "Done"),
				Lang.t("Betrag", "Amount"), "Start", Lang.t("Ende", "End"), Lang.t("Ø Kill-Zeit (s)", "Avg kill time (s)"), Lang.t("Status", "Status"));
		for (io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.Record r : io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.history()) {
			t.add(r.customer, r.category, r.amount, r.done, num(r.total), date(r.start), date(r.end), dec(r.avgKill, 2), Lang.t("abgeschlossen", "finished"));
		}
		for (io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.Customer c : io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.customers()) {
			for (io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.Order o : c.orders) {
				t.add(c.name, o.category, o.requested, o.done, num(o.total()), date(o.createdAt), "", dec(c.avgKill(), 2), Lang.t("läuft", "running"));
			}
		}
		return t;
	}

	private static Table carryPayments() {
		Table t = new Table(Lang.t("Datum", "Date"), Lang.t("Kunde", "Customer"), Lang.t("Betrag", "Amount"), Lang.t("Art", "Type"));
		for (io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.Payment p : io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.payments()) {
			t.add(date(p.at), p.customer, num(p.amount), p.trade ? Lang.t("Handel", "Trade") : Lang.t("von Hand", "manual"));
		}
		return t;
	}

	// ------------------------------------------------------------------ Schreiben und Formate

	private static boolean german() {
		return Lang.german();
	}

	private static char separator() {
		return german() ? ';' : ',';
	}

	/** @return Anzahl Datenzeilen */
	private static int write(Path dir, String name, Table table) throws IOException {
		try (Writer w = Files.newBufferedWriter(dir.resolve(name), StandardCharsets.UTF_8)) {
			w.write('﻿'); // BOM: Excel erkennt UTF-8 (Umlaute)
			writeRow(w, table.header);
			for (List<String> row : table.rows) writeRow(w, row);
		}
		return table.rows.size();
	}

	private static void writeRow(Writer w, List<String> cells) throws IOException {
		char sep = separator();
		for (int i = 0; i < cells.size(); i++) {
			if (i > 0) w.write(sep);
			w.write(escape(cells.get(i), sep));
		}
		w.write("\r\n");
	}

	private static String escape(String s, char sep) {
		if (s.indexOf(sep) >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0) return '"' + s.replace("\"", "\"\"") + '"';
		return s;
	}

	/** Ganze Zahl ohne Tausendertrennzeichen (damit Tabellenprogramme sie als Zahl erkennen). */
	private static String num(double v) {
		return String.valueOf(Math.round(v));
	}

	/** Kommazahl im Format der Spielsprache (ohne Tausendertrennzeichen); leer bei unbekannten Werten (NaN oder -1). */
	private static String dec(double v, int digits) {
		if (Double.isNaN(v) || v == -1) return "";
		return String.format(german() ? Locale.GERMAN : Locale.US, "%." + digits + "f", v);
	}

	private static String date(long millis) {
		if (millis <= 0) return "";
		DateTimeFormatter f = DateTimeFormatter.ofPattern(german() ? "dd.MM.yyyy HH:mm" : "yyyy-MM-dd HH:mm");
		return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(f);
	}
}
