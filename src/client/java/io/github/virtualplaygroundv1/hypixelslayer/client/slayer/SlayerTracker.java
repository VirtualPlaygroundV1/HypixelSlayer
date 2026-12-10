package io.github.virtualplaygroundv1.hypixelslayer.client.slayer;

import io.github.virtualplaygroundv1.hypixelslayer.HypixelSlayer;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.AlertHud;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Verfolgt die aktuelle Slayer-Quest und löst die Meldungen (Chat, Bildschirm, Sound) aus.
 *
 * Zeitmessung wie Hypixel/Maddox: von "Slay the boss!" bis "Boss slain!" in der Seitenleiste.
 * Die Seitenleiste wird jeden Tick gelesen und ist schneller als die Chat-Nachrichten
 * ("NICE! SLAYER BOSS SLAIN!" kommt ca. 1 s später). Der Chat dient nur als Ersatz.
 */
public final class SlayerTracker {
	private SlayerTracker() {}

	/** Ab diesem Anteil am Quest-Fortschritt gilt der Boss als "kurz vor dem Spawn". */
	private static final double SPAWN_SOON_THRESHOLD = 0.85;
	private static final long SECOND = 1_000_000_000L;

	private static final Pattern BOSS_NAME = Pattern.compile(
			"(Revenant Horror|Atoned Horror|Tarantula Broodfather|Conjoined Brood|Sven Packmaster|Voidgloom Seraph|Inferno Demonlord|Riftstalker Bloodfiend)\\s+([IVX]+)\\b");
	private static final Pattern PROGRESS = Pattern.compile(
			"\\(?([\\d.,]+k?)\\s*/\\s*([\\d.,]+k?)\\)?\\s*(Combat|Kills)", Pattern.CASE_INSENSITIVE);

	private enum State { IDLE, QUEST, BOSS_ALIVE }

	private static State state = State.IDLE;
	private static boolean spawnSoonShown = false;
	private static String bossName = null;
	/** Zeitpunkt des Boss-Spawns (System.nanoTime), 0 = unbekannt. */
	private static long spawnTime = 0;
	private static long lastCocoonTime = 0;
	/** Die laufende Quest begann kurz nach einem Cocoon, also direkt mit dem Boss. */
	private static boolean cocoonQuest = false;
	/** Wann "Slay the boss!" zuerst in der Seitenleiste stand, 0 = Spawn kam über den Chat. */
	private static long sidebarSlayAt = 0;
	/** Entity-ID des "Spawned by"-Schilds unseres Bosses; verschwindet es, ist der Boss tot. */
	private static int bossStandId = -1;
	private static double lastStandDistanceSqr = Double.MAX_VALUE;
	/** Zeit zwischen dem Start von Hypixels Uhr und der Nachricht "SLAYER BOSS! ... spawned!" (aus Messungen). */
	private static final long SPAWN_ANIMATION = 1_500_000_000L;
	/** Seit wie vielen Ticks wieder Quest-Fortschritt angezeigt wird, obwohl wir den Boss für lebendig halten. */
	private static int progressWhileAliveTicks = 0;
	/** Wartende Meldung für einen normalen Mob-Cocoon (Bloodshot); wird verworfen, falls es doch der Boss war. */
	private static int pendingMobCocoonTicks = -1;
	private static String pendingMobCocoonName = null;
	private static String lastDebugQuestLines = "";
	/**
	 * Bis dahin (System.nanoTime) die Seitenleiste nicht auswerten: Nach einem Kill oder Quest-Start zeigt sie
	 * bis zu 1 s lang noch den alten Stand ("Slay the boss!" / "Boss slain!") und würde einen zweiten Kill auslösen.
	 */
	private static long sidebarIgnoreUntil = 0;
	private static final long SIDEBAR_STALE = 2 * SECOND;

	// ---------- Daten für das HUD
	/** true, solange in der Seitenleiste eine Slayer-Quest steht. */
	private static boolean questVisible = false;
	/** Seitenleiste zeigt "Boss slain!" – Quest muss bei Maddox abgeholt werden. */
	private static boolean bossSlainVisible = false;
	private static double progressCur = -1, progressMax = -1;
	private static String progressUnit = "";
	/** Zeitpunkt "SLAYER QUEST STARTED" (System.nanoTime), 0 = unbekannt. */
	private static long questStartTime = 0;
	/** Letzte Kill-Zeit und Quest-Gesamtzeit in Sekunden, -1 = unbekannt. */
	private static double lastKillSeconds = -1, lastQuestSeconds = -1;
	/** Wann der letzte Boss starb (System.nanoTime), 0 = noch keiner. */
	private static long lastKillAt = 0;

	public enum HudStatus { NONE, KILL_MOBS, SPAWN_SOON, BOSS_ALIVE, CLAIM }

	public static boolean questVisible() { return questVisible; }
	public static String bossName() { return bossName; }
	public static double progressCur() { return progressCur; }
	public static double progressMax() { return progressMax; }
	public static String progressUnit() { return progressUnit; }
	public static double spawnSoonThreshold() { return SPAWN_SOON_THRESHOLD; }

	/**
	 * Geschätzte Sekunden bis zum Boss-Spawn, -1 = unbekannt.
	 * Mischung aus zwei Schätzungen: wie lange deine letzten Quests dieser Stufe gedauert haben (zählt am Anfang)
	 * und wie schnell der Fortschritt dieser Quest wächst (zählt mit steigendem Fortschritt immer mehr).
	 */
	public static double etaSeconds() {
		if (state != State.QUEST || questStartTime <= 0 || cocoonQuest) return -1;
		long now = System.nanoTime();
		double elapsed = (now - questStartTime) / (double) SECOND;
		double expected = expectedMobPhase();
		// Schon länger als sonst: dann zählt nur noch der Fortschritt (sonst stünde dort ewig ~0:01)
		double fromHistory = expected > elapsed ? expected - elapsed : -1;
		double p = progressMax > 0 && now >= sidebarIgnoreUntil ? Math.min(1, progressCur / progressMax) : -1;
		double fromProgress = p >= 0.05 && elapsed >= 2 ? elapsed * (1 - p) / p : -1;
		if (fromHistory >= 0 && fromProgress >= 0) return (1 - p) * fromHistory + p * fromProgress;
		return fromHistory >= 0 ? fromHistory : fromProgress;
	}

	/** Typische Dauer der Mob-Phase dieser Boss-Stufe: Median der letzten 10 Quests (gespeichert), sonst der Durchschnitt. */
	private static double expectedMobPhase() {
		if (bossName == null) return -1;
		CocoonStats.Stats s = CocoonStats.get(bossName);
		if (s == null) return -1;
		if (s.recentMobPhases != null && !s.recentMobPhases.isEmpty()) {
			List<Double> sorted = new ArrayList<>(s.recentMobPhases);
			java.util.Collections.sort(sorted);
			return sorted.get(sorted.size() / 2);
		}
		return s.averageMobPhase();
	}

	private static long etaCheckAt = 0;
	private static double etaCheckPredicted = -1;

	/** Debug: Schätzung bei 50 % Fortschritt merken, beim Spawn mit der echten Zeit vergleichen. */
	private static void checkEta(long now) {
		if (etaCheckAt != 0 || progressMax <= 0 || progressCur / progressMax < 0.5) return;
		double eta = etaSeconds();
		if (eta >= 0) {
			etaCheckAt = now;
			etaCheckPredicted = eta;
		}
	}
	public static double lastKillSeconds() { return lastKillSeconds; }
	public static double lastQuestSeconds() { return lastQuestSeconds; }
	public static long lastKillAt() { return lastKillAt; }
	public static boolean bossAlive() { return state == State.BOSS_ALIVE; }
	/** Sekunden seit dem Boss-Spawn, -1 = unbekannt. */
	public static double bossSeconds() {
		return state == State.BOSS_ALIVE && spawnTime > 0 ? (System.nanoTime() - spawnTime) / (double) SECOND : -1;
	}

	/** Sekunden seit dem Quest-Start, -1 = unbekannt. */
	public static double questSeconds() {
		return state != State.IDLE && questStartTime > 0 ? (System.nanoTime() - questStartTime) / (double) SECOND : -1;
	}

	public static HudStatus hudStatus() {
		return switch (state) {
			case BOSS_ALIVE -> HudStatus.BOSS_ALIVE;
			case QUEST -> progressMax > 0 && progressCur / progressMax >= SPAWN_SOON_THRESHOLD ? HudStatus.SPAWN_SOON : HudStatus.KILL_MOBS;
			case IDLE -> bossSlainVisible ? HudStatus.CLAIM : HudStatus.NONE;
		};
	}

	// ------------------------------------------------------------------ Chat

	public static void onChat(Component message, boolean overlay) {
		if (overlay) return; // Aktionsleiste (Leben/Mana) ignorieren
		long now = System.nanoTime();
		if (debug()) HypixelSlayer.LOGGER.info("[Debug] {} Chat: {}", rel(now), Sidebar.clean(message.getString()));

		// Hypixel schickt manche Meldungen als mehrzeiligen Block, daher jede Zeile einzeln prüfen.
		for (String raw : message.getString().split("\\R")) {
			String line = Sidebar.clean(raw);
			if (line.isEmpty()) continue;

			if (line.startsWith("SLAYER QUEST STARTED")) {
				onQuestStarted();
			} else if (line.startsWith("SLAYER BOSS!") && line.contains("spawned")) {
				// Kommt genau SPAWN_ANIMATION nach dem Start von Hypixels Uhr -> Startzeit präzisieren
				if (state == State.BOSS_ALIVE && sidebarSlayAt > 0 && now - sidebarSlayAt < 3 * SECOND) {
					spawnTime = clamp(now - SPAWN_ANIMATION, sidebarSlayAt - SECOND, sidebarSlayAt);
					if (debug()) HypixelSlayer.LOGGER.info("[Kill-Zeit] Start präzisiert: {} vor 'Slay the boss!'",
							String.format(Locale.GERMAN, "%.2f s", (sidebarSlayAt - spawnTime) / (double) SECOND));
				} else if (state != State.BOSS_ALIVE) {
					onBossSpawned(now, false); // Seitenleiste verpasst
				}
			} else if (line.startsWith("Your Slayer Kill gave you")) {
				// Erscheint im exakten Moment, in dem der Boss stirbt
				if (state == State.BOSS_ALIVE) {
					onBossKilled(now);
				} else if (state == State.QUEST && cocoonQuest) {
					// Boss aus dem Cocoon getötet, bevor die Seitenleiste ihn gezeigt hat
					spawnTime = questStartTime;
					onBossKilled(now);
				}
			} else if (line.contains("SLAYER BOSS SLAIN")) {
				// Letzter Ersatz: diese Nachricht kommt ca. 1 s nach dem Kill
				if (state == State.BOSS_ALIVE) onBossKilled(now - SECOND);
			} else if (line.startsWith("SLAYER QUEST FAILED")) {
				onQuestFailed();
			} else if (line.toUpperCase(Locale.ROOT).contains("COCOONED YOUR SLAYER BOSS")) {
				onBossCocooned(now);
				// Der Cocoon ist zugleich der Kill-Moment
				if (state == State.BOSS_ALIVE) onBossKilled(now);
			} else if (line.startsWith("CAUGHT! You cocooned")) {
				// Kann auch beim Boss kommen – kurz warten, ob noch die Boss-Meldung folgt.
				String name = line.replaceFirst("^CAUGHT! You cocooned (an? )?", "").replaceAll("!$", "").trim();
				pendingMobCocoonName = name.isEmpty() ? "Mob" : name;
				pendingMobCocoonTicks = 10;
			}
		}
	}

	// ------------------------------------------------------------------ Ereignisse

	private static void onQuestStarted() {
		state = State.QUEST;
		spawnSoonShown = false;
		spawnTime = 0;
		progressWhileAliveTicks = 0;
		questStartTime = System.nanoTime();
		etaCheckAt = 0;
		sidebarIgnoreUntil = questStartTime + SIDEBAR_STALE;
		// Kurz nach einem Cocoon startet die Quest direkt mit dem geschlüpften Boss
		cocoonQuest = lastCocoonTime != 0 && questStartTime - lastCocoonTime < 30 * SECOND;
		// Nur die erste Quest nach dem Cocoon startet mit dem Boss, die danach wieder normal
		lastCocoonTime = 0;
		progressCur = progressMax = -1;
		if (SlayerConfig.get(SlayerOptions.CHAT_QUEST_START)) {
			chat(Component.literal(Lang.t("Slayer-Quest gestartet. Viel Erfolg!", "Slayer quest started. Good luck!")).withStyle(ChatFormatting.GRAY));
		}
	}

	private static void onSpawnSoon() {
		spawnSoonShown = true;
		if (SlayerConfig.get(SlayerOptions.CHAT_SPAWN_SOON)) {
			chat(Component.literal(Lang.t((bossName != null ? bossName : "Der Boss") + " spawnt gleich!",
					(bossName != null ? bossName : "The boss") + " is spawning soon!")).withStyle(ChatFormatting.YELLOW));
		}
		if (SlayerConfig.get(SlayerOptions.TITLE_SPAWN_SOON)) {
			AlertHud.show(Lang.t("Boss spawnt gleich!", "Boss spawning soon!"), bossName,
					SlayerOptions.alertColor(SlayerOptions.TITLE_SPAWN_SOON_COLOR, AlertHud.COLOR_SPAWN_SOON));
		}
		if (SlayerConfig.get(SlayerOptions.SOUND_SPAWN_SOON)) sound(true, 1.0f);
	}

	/**
	 * @param fromSidebar true: erkannt über "Slay the boss!" (bis zu 1 s verzögert, Start ≈ 0,5 s davor),
	 *                    false: erkannt über die Chat-Nachricht "SLAYER BOSS! ... spawned!" (Start = 1,5 s davor)
	 */
	private static void onBossSpawned(long now, boolean fromSidebar) {
		state = State.BOSS_ALIVE;
		TimeAnalysis.start(bossName);
		spawnSoonShown = true;
		progressWhileAliveTicks = 0;
		bossStandId = -1;
		sidebarSlayAt = fromSidebar ? now : 0;
		if (etaCheckAt > 0 && debug()) {
			double real = (now - etaCheckAt) / (double) SECOND;
			HypixelSlayer.LOGGER.info(String.format(Locale.GERMAN, "[ETA] Schätzung bei 50 %%: %.1f s, tatsächlich %.1f s (Abweichung %+.1f s)",
					etaCheckPredicted, real, etaCheckPredicted - real));
		}
		etaCheckAt = 0;
		spawnTime = fromSidebar ? now - SECOND / 2 : now - SPAWN_ANIMATION;
		// Nach einem Cocoon (Primordial Belt) startet die nächste Quest direkt mit dem Boss, ohne "SLAYER BOSS! spawned"-Nachricht.
		// Die Seitenleiste wird direkt nach dem Quest-Start kurz ignoriert, also ab dem Quest-Start messen.
		if (fromSidebar && cocoonQuest && questStartTime > 0 && now - questStartTime < 5 * SECOND) {
			spawnTime = questStartTime;
			sidebarSlayAt = 0; // keine spätere Korrektur über die Spawn-Nachricht
			if (debug()) HypixelSlayer.LOGGER.info("[Kill-Zeit] Boss aus Cocoon: Start = Quest-Start");
		} else if (!cocoonQuest && questStartTime > 0 && spawnTime > questStartTime) {
			// Dauer der Mob-Phase (für die gesparte Zeit in der Cocoon-Bilanz)
			double phase = (spawnTime - questStartTime) / (double) SECOND;
			if (debug()) {
				HypixelSlayer.LOGGER.info(String.format(Locale.GERMAN, "[ETA] Mob-Phase %.1f s (erwartet %.1f s)", phase, expectedMobPhase()));
			}
			CocoonStats.onMobPhase(bossName, phase);
		}
		if (debug()) HypixelSlayer.LOGGER.info("[Kill-Zeit] Boss-Spawn erkannt ({})", fromSidebar ? "Seitenleiste" : "Chat");

		String name = bossName != null ? bossName : Lang.t("Dein Slayer-Boss", "Your slayer boss");
		if (SlayerConfig.get(SlayerOptions.CHAT_SPAWN)) {
			chat(Component.literal(name + Lang.t(" ist gespawnt!", " spawned!")).withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
		}
		if (SlayerConfig.get(SlayerOptions.TITLE_SPAWN)) {
			AlertHud.show(Lang.t("Boss gespawnt!", "Boss spawned!"), bossName, SlayerOptions.alertColor(SlayerOptions.TITLE_SPAWN_COLOR, AlertHud.COLOR_SPAWN));
		}
		if (SlayerConfig.get(SlayerOptions.SOUND_SPAWN)) sound(true, 1.6f);
	}

	/** @param deathTime bestmöglich geschätzter Todeszeitpunkt (System.nanoTime) */
	private static void onBossKilled(long deathTime) {
		// Nur einmal pro Boss: danach ist der Status IDLE und weitere Kill-Signale werden ignoriert
		if (state == State.IDLE) return;
		long now = System.nanoTime();

		double seconds = spawnTime > 0 ? Math.max(0, (deathTime - spawnTime) / (double) SECOND) : -1;
		if (debug()) HypixelSlayer.LOGGER.info("[Kill-Zeit] {} Boss besiegt, Kill-Zeit {} s", rel(now),
				String.format(Locale.GERMAN, "%.2f", seconds));
		lastKillSeconds = seconds;
		lastQuestSeconds = questStartTime > 0 ? Math.max(0, (deathTime - questStartTime) / (double) SECOND) : -1;
		lastKillAt = now;
		sidebarIgnoreUntil = now + SIDEBAR_STALE;
		// Direkt nach einem Cocoon meldet Hypixel ebenfalls "Boss slain!" – dann die Cocoon-Meldung stehen lassen
		boolean cocooned = lastCocoonTime != 0 && now - lastCocoonTime < 5 * SECOND;

		// Cocoon-Bilanz und Glücks-Meter zählen jeden Boss
		CocoonStats.onBossKilled(bossName);
		LuckStats.onBossKilled(bossName);

		// Kill-Zeit-Statistik (nur mit bekannter Startzeit)
		KillStats.Result stats = null;
		if (seconds > 0 && bossName != null && SlayerConfig.get(SlayerOptions.KILL_STATS)) {
			stats = KillStats.record(bossName, seconds);
		}

		if (SlayerConfig.get(SlayerOptions.CHAT_KILL)) {
			MutableComponent msg = Component.literal((bossName != null ? bossName : "Slayer-Boss") + Lang.t(" besiegt", " killed"))
					.withStyle(ChatFormatting.GREEN);
			if (seconds >= 0) {
				msg.append(Component.literal(" in " + seconds(seconds)).withStyle(ChatFormatting.WHITE));
			}
			msg.append(Component.literal("!").withStyle(ChatFormatting.GREEN));
			// Vergleich: 0 = aus, 1 = Bestzeit, 2 = Durchschnitt, 3 = beides
			int compare = SlayerConfig.choice(SlayerOptions.KILL_CHAT_COMPARE);
			if (stats != null && compare > 0 && SlayerOptions.KILL_CHAT_COMPARE.parentEnabled() && stats.previousBest() > 0) {
				String text = switch (compare) {
					case 1 -> "PB " + seconds(stats.stats().best);
					case 2 -> "Ø " + seconds(stats.stats().recentAverage());
					default -> "PB " + seconds(stats.stats().best) + " · Ø " + seconds(stats.stats().recentAverage());
				};
				msg.append(Component.literal("  (" + text + ")").withStyle(ChatFormatting.GRAY));
			}
			chat(msg);
		}
		if (stats != null && stats.personalBest()) onPersonalBest(seconds, stats.previousBest(), cocooned);
		// Zeitanalyse: Aufteilung des Kampfs speichern (und je nach Einstellung im Chat zeigen)
		TimeAnalysis.finish(bossName, seconds);
		if (!cocooned && !(stats != null && stats.personalBest() && SlayerConfig.active(SlayerOptions.KILL_PB_TITLE))
				&& SlayerConfig.get(SlayerOptions.TITLE_KILL)) {
			String sub = bossName != null ? bossName : "";
			if (seconds >= 0) {
				String time = String.format(Lang.german() ? Locale.GERMAN : Locale.US, "%.1f s", seconds);
				sub = sub.isEmpty() ? time : sub + "  ·  " + time;
			}
			AlertHud.show(Lang.t("Boss besiegt!", "Boss killed!"), sub, SlayerOptions.alertColor(SlayerOptions.TITLE_KILL_COLOR, AlertHud.COLOR_KILL));
		}
		// Bei einer neuen Bestzeit mit eigenem Ton und nach einem Cocoon keinen zweiten Ton
		boolean pbSound = stats != null && stats.personalBest() && SlayerConfig.active(SlayerOptions.KILL_PB_SOUND);
		if (!cocooned && !pbSound && SlayerConfig.get(SlayerOptions.SOUND_KILL)) sound(true, 2.0f);
		reset();
	}

	private static void onPersonalBest(double seconds, double previous, boolean cocooned) {
		String diff = "−" + seconds(previous - seconds);
		if (SlayerConfig.active(SlayerOptions.KILL_PB_CHAT)) {
			chat(Component.literal(Lang.t("Neue Bestzeit! ", "New personal best! ")).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
					.append(Component.literal(bossName + ": " + seconds(seconds)).withStyle(s -> s.withBold(false).withColor(ChatFormatting.WHITE)))
					.append(Component.literal(" (" + diff + Lang.t(", vorher ", ", was ") + seconds(previous) + ")")
							.withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY))));
		}
		// Bei einem Cocoon steht dort schon die Cocoon-Meldung
		if (!cocooned && SlayerConfig.active(SlayerOptions.KILL_PB_TITLE)) {
			AlertHud.showImportant(Lang.t("Neue Bestzeit!", "New personal best!"), bossName + "  ·  " + seconds(seconds) + "  (" + diff + ")",
					SlayerOptions.alertColor(SlayerOptions.KILL_PB_TITLE_COLOR, AlertHud.COLOR_SPAWN_SOON));
		}
		if (SlayerConfig.active(SlayerOptions.KILL_PB_SOUND)) {
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.0f));
		}
	}

	/** "12,4 s" bzw. "12.4 s". */
	public static String seconds(double s) {
		return String.format(Lang.german() ? Locale.GERMAN : Locale.US, "%.1f s", s);
	}

	private static void onBossCocooned(long now) {
		lastCocoonTime = now;
		pendingMobCocoonTicks = -1; // Die allgemeine "CAUGHT!"-Meldung gehörte zum Boss
		long saved = CocoonStats.onCocoon(bossName);
		// Die Cocoon-Bilanz zählt immer, gemeldet wird nur mit "Slayer-Bosse"
		if (!SlayerConfig.get(SlayerOptions.COCOON_BOSSES)) return;
		if (SlayerConfig.get(SlayerOptions.CHAT_COCOON)) {
			MutableComponent msg = Component.literal((bossName != null ? bossName : Lang.t("Dein Slayer-Boss", "Your slayer boss")) + " cocooned! ")
					.withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD)
					.append(Component.literal(Lang.t("Die nächste Quest startet direkt mit dem Boss.",
							"The next quest starts directly with the boss.")).withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY)));
			CocoonStats.Stats cs = CocoonStats.get(bossName);
			if (saved > 0 && cs != null) {
				msg.append(Component.literal(Lang.t(" Gespart: ", " Saved: ") + io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format.fixedShort(saved)
								+ Lang.t(" (insgesamt ", " (total ") + io.github.virtualplaygroundv1.hypixelslayer.client.profit.Format.fixedShort(cs.savedCoins) + ")")
						.withStyle(s -> s.withBold(false).withColor(ChatFormatting.GOLD)));
			}
			chat(msg);
		}
		if (SlayerConfig.get(SlayerOptions.TITLE_COCOON)) {
			AlertHud.show("Boss cocooned!", bossName != null ? bossName : "Primordial Belt", SlayerOptions.alertColor(SlayerOptions.TITLE_COCOON_COLOR, AlertHud.COLOR_COCOON));
		}
		if (SlayerConfig.get(SlayerOptions.SOUND_COCOON)) sound(false, 1.2f);
	}

	private static void onMobCocooned(String name) {
		// Slayer-Mini-Boss oder normaler Mob: jeweils eigene Einstellung
		boolean mini = SlayerMobs.miniboss(name) != null;
		if (!SlayerConfig.get(mini ? SlayerOptions.COCOON_MINIBOSSES : SlayerOptions.COCOON_MOBS)) return;
		if (SlayerConfig.get(SlayerOptions.CHAT_COCOON)) {
			chat(Component.literal(name + " cocooned!").withStyle(ChatFormatting.LIGHT_PURPLE));
		}
		if (SlayerConfig.get(SlayerOptions.TITLE_COCOON)) {
			AlertHud.show(mini ? "Miniboss cocooned!" : "Mob cocooned!", name,
					SlayerOptions.alertColor(SlayerOptions.TITLE_COCOON_COLOR, AlertHud.COLOR_COCOON));
		}
		if (SlayerConfig.get(SlayerOptions.SOUND_COCOON)) sound(false, 1.4f);
	}

	private static void onQuestFailed() {
		if (state != State.IDLE && SlayerConfig.get(SlayerOptions.CHAT_KILL)) {
			chat(Component.literal(Lang.t("Slayer-Quest fehlgeschlagen.", "Slayer quest failed.")).withStyle(ChatFormatting.RED));
		}
		reset();
	}

	private static void reset() {
		TimeAnalysis.abort();
		state = State.IDLE;
		spawnSoonShown = false;
		spawnTime = 0;
		progressWhileAliveTicks = 0;
		questStartTime = 0;
		cocoonQuest = false;
	}

	// ------------------------------------------------------------------ Seitenleiste (jeden Tick)

	public static void tick(Minecraft mc) {
		AlertHud.tick();

		if (pendingMobCocoonTicks >= 0 && pendingMobCocoonTicks-- == 0) {
			onMobCocooned(pendingMobCocoonName);
		}
		if (mc.level == null || mc.player == null) {
			questVisible = false;
			return;
		}

		List<String> lines = Sidebar.lines();
		int questIndex = -1;
		for (int i = 0; i < lines.size(); i++) {
			if (lines.get(i).contains("Slayer Quest")) {
				questIndex = i;
				break;
			}
		}
		questVisible = questIndex >= 0;
		if (questIndex < 0) {
			bossSlainVisible = false;
			return;
		}
		long now = System.nanoTime();

		List<String> questLines = lines.subList(questIndex + 1, Math.min(lines.size(), questIndex + 4));
		if (debug()) {
			String joined = String.join(" | ", questLines);
			if (!joined.equals(lastDebugQuestLines)) {
				lastDebugQuestLines = joined;
				HypixelSlayer.LOGGER.info("[Debug] {} Seitenleiste: {}", rel(now), joined);
			}
		}

		boolean slayTheBoss = false;
		boolean bossSlain = false;
		double progress = -1;
		for (String line : questLines) {
			Matcher boss = BOSS_NAME.matcher(line);
			if (boss.find()) bossName = boss.group(1) + " " + boss.group(2);
			if (line.contains("Slay the boss")) slayTheBoss = true;
			if (line.contains("Boss slain")) bossSlain = true;
			Matcher p = PROGRESS.matcher(line);
			if (p.find()) {
				double cur = parseNumber(p.group(1));
				double max = parseNumber(p.group(2));
				if (max > 0) {
					progress = cur / max;
					progressCur = cur;
					progressMax = max;
					progressUnit = p.group(3).equalsIgnoreCase("Kills") ? "Kills" : "XP";
				}
			}
		}
		bossSlainVisible = bossSlain;
		if (progress < 0) progressCur = progressMax = -1;
		if (now < sidebarIgnoreUntil) return; // Seitenleiste noch veraltet
		if (state == State.QUEST && progress >= 0) checkEta(now);

		switch (state) {
			case IDLE -> {
				// Quest läuft, obwohl wir die Start-Nachricht verpasst haben (z. B. nach dem Einloggen): still übernehmen
				if (progress >= 0) {
					state = State.QUEST;
					spawnSoonShown = progress >= SPAWN_SOON_THRESHOLD;
				} else if (slayTheBoss) {
					state = State.BOSS_ALIVE; // Startzeit unbekannt -> keine Kill-Zeit
				}
			}
			case QUEST -> {
				if (slayTheBoss) {
					onBossSpawned(now, true);
				} else if (bossSlain) {
					// Spawn verpasst, Boss schon tot (beim Cocoon-Boss ab Quest-Start messen)
					if (cocoonQuest) spawnTime = questStartTime;
					onBossKilled(now - SECOND / 2);
				} else if (!spawnSoonShown && progress >= SPAWN_SOON_THRESHOLD) {
					onSpawnSoon();
				}
			}
			case BOSS_ALIVE -> {
				if (trackBossStand(mc)) {
					onBossKilled(now); // Namensschild verschwunden = Boss tot (genau)
				} else if (bossSlain) {
					// Seitenleiste ist bis zu 1 s verzögert -> im Mittel 0,5 s
					onBossKilled(now - SECOND / 2);
				} else if (progress >= 0 && ++progressWhileAliveTicks > 40) {
					// Wir dachten, der Boss lebt, aber die Quest zeigt wieder Fortschritt: Kill wurde verpasst.
					state = State.QUEST;
					spawnTime = 0;
					questStartTime = 0;
					progressWhileAliveTicks = 0;
					spawnSoonShown = progress >= SPAWN_SOON_THRESHOLD;
				}
			}
		}
	}

	/**
	 * Sucht das Schild "Spawned by: <Spielername>" unseres Bosses und meldet, ob es wieder verschwunden ist.
	 * @return true, sobald das zuvor gefundene Schild weg ist (Boss tot)
	 */
	private static boolean trackBossStand(Minecraft mc) {
		if (bossStandId >= 0) {
			Entity stand = mc.level.getEntity(bossStandId);
			if (stand == null || stand.isRemoved()) {
				// Nur werten, wenn der Spieler nah genug war (sonst evtl. nur außer Sichtweite)
				bossStandId = -1;
				return lastStandDistanceSqr < 32 * 32;
			}
			lastStandDistanceSqr = stand.distanceToSqr(mc.player);
			return false;
		}
		String me = mc.player.getName().getString();
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (!(entity instanceof ArmorStand) || !entity.hasCustomName() || entity.getCustomName() == null) continue;
			String text = Sidebar.clean(entity.getCustomName().getString());
			if (text.contains("Spawned by") && text.contains(me)) {
				bossStandId = entity.getId();
				lastStandDistanceSqr = entity.distanceToSqr(mc.player);
				if (debug()) HypixelSlayer.LOGGER.info("[Kill-Zeit] {} Boss-Schild gefunden", rel(System.nanoTime()));
				break;
			}
		}
		return false;
	}

	private static long clamp(long v, long min, long max) {
		return Math.max(min, Math.min(max, v));
	}

	private static double parseNumber(String s) {
		String t = s.toLowerCase(Locale.ROOT).replace(",", "");
		double factor = 1;
		if (t.endsWith("k")) {
			factor = 1000;
			t = t.substring(0, t.length() - 1);
		}
		try {
			return Double.parseDouble(t) * factor;
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	// ------------------------------------------------------------------ Hilfen

	private static boolean debug() {
		return SlayerConfig.get(SlayerOptions.DEBUG);
	}

	private static String rel(long t) {
		if (spawnTime <= 0) return "–";
		return String.format(Locale.GERMAN, "+%.2f s", (t - spawnTime) / (double) SECOND);
	}

	public static void chat(Component message) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		MutableComponent prefix = Component.literal("[Slayer] ").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.BOLD);
		// Präfix und Nachricht nebeneinander anhängen, damit die Nachricht nicht fett "erbt"
		mc.player.sendSystemMessage(Component.empty().append(prefix).append(message));
	}

	private static void sound(boolean pling, float pitch) {
		Minecraft mc = Minecraft.getInstance();
		if (pling) {
			mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, pitch));
		} else {
			mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, pitch));
		}
	}

	/** Für /slayer debug: aktuelle Seitenleiste und Boss-Schilder in den Chat schreiben. */
	public static void dumpSidebar() {
		List<String> lines = Sidebar.lines();
		chat(Component.literal("Seitenleiste (" + lines.size() + " Zeilen), Status: " + state
				+ (bossName != null ? ", Boss: " + bossName : "")).withStyle(ChatFormatting.GRAY));
		for (String line : lines) {
			chat(Component.literal("  " + line).withStyle(ChatFormatting.WHITE));
			HypixelSlayer.LOGGER.info("[Debug] Sidebar: {}", line);
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null) {
			for (Entity entity : mc.level.entitiesForRendering()) {
				if (entity instanceof ArmorStand && entity.hasCustomName() && entity.getCustomName() != null) {
					String name = Sidebar.clean(entity.getCustomName().getString());
					if (name.contains("Spawned by")) {
						chat(Component.literal("Boss-Schild gefunden: " + name).withStyle(ChatFormatting.GREEN));
					}
				}
			}
		}
	}
}
