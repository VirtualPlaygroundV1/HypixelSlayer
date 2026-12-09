package io.github.virtualplaygroundv1.hypixelslayer.client.config;

import io.github.virtualplaygroundv1.hypixelslayer.client.Lang;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig.Option;

import java.util.List;
import java.util.Map;

/** Alle Einstellungen der Mod. Reihenfolge = Reihenfolge im Menü. Texte auf Deutsch mit englischer Übersetzung. */
public final class SlayerOptions {
	private SlayerOptions() {}

	public static final List<String> CATEGORIES = List.of("Allgemein", "HUD", "Profit-Tracker", "Statistik", "Carries", "Boss-Hilfen", "Meldungen", "Sounds", "Debug");

	/** Englische Namen für Kategorien und Abschnitte (Schlüssel = deutscher Name). */
	private static final Map<String, String> EN = Map.ofEntries(
			Map.entry("Allgemein", "General"),
			Map.entry("Meldungen", "Alerts"),
			Map.entry("Darstellung", "Appearance"),
			Map.entry("Gebiete", "Areas"),
			Map.entry("Seltene Drops", "Rare Drops"),
			Map.entry("Bank-Wächter", "Bank Guard"),
			Map.entry("Verkaufs-Assistent", "Sell Assistant"),
			Map.entry("Anzeige", "Display"),
			Map.entry("Warnungen", "Warnings"),
			Map.entry("Bildschirm", "Screen"),
			Map.entry("RNG-Meter", "RNG Meter"),
			Map.entry("Kill-Zeiten", "Kill Times"),
			Map.entry("Statistik", "Statistics"),
			Map.entry("Neue Bestzeit", "New Personal Best"),
			Map.entry("Glücks-Meter", "Luck Meter"),
			Map.entry("Level-Prognose", "Level Forecast"),
			Map.entry("Entwicklung", "Development"),
			Map.entry("Boss-Hilfen", "Boss Helpers"),
			Map.entry("Alle Bosse", "All Bosses"));

	/** Kategorie- oder Abschnittsname in der Spielsprache. */
	public static String label(String german) {
		return Lang.german() ? german : EN.getOrDefault(german, german);
	}

	// Profit-Tracker (nach SkyHanni, gleiche Standardwerte)
	public static final Option PROFIT_ENABLED = new Option("profit_enabled", "Profit-Tracker", "Profit-Tracker", "Profit-Tracker anzeigen",
			"Zählt alle Items, die du beim Slayer aufhebst, merkt sich, was die Quest-Starts kosten, und berechnet den Gesamtprofit. "
					+ "Bedienen: Inventar öffnen und mit der Maus über den Tracker.", true)
			.en("Show Profit Tracker", "Counts all items you pick up while doing slayer, keeps track of how much you pay for starting "
					+ "slayer quests and calculates the overall profit. Use it by opening your inventory and hovering the tracker.");
	public static final Option PROFIT_AFK_TIMEOUT = Option.number(PROFIT_ENABLED, "profit_afk_timeout", "AFK-Timer",
			"Pausiert den Tracker, wenn er so viele Sekunden lang nicht verändert wurde. Minimum 15, maximal 900 Sekunden.", 60, 15, 900)
			.en("AFK Timeout", "Pause the trackers if it is not modified for this amount of seconds. Minimum 15, maximum 900 seconds is allowed.");
	public static final Option PROFIT_SHOW_UPTIME = new Option(PROFIT_ENABLED, "profit_show_uptime", "Uptime anzeigen",
			"Zeigt, wie lange der Tracker aktiv war.", true)
			.en("Show Uptime", "Show how long the tracker has been active.");
	public static final Option PROFIT_ONLY_SESSION_UPTIME = new Option(PROFIT_ENABLED, "profit_only_session_uptime", "Uptime nur in der Session",
			"Uptime und Profit pro Stunde nur in der Anzeige \"Session\" zeigen, nicht bei \"Gesamt\".", true)
			.en("Only Show Session Uptime", "Only show uptime and profit per hour when the tracker is in session mode.");
	public static final Option PROFIT_PER_HOUR = new Option(PROFIT_ENABLED, "profit_per_hour", "Profit pro Stunde",
			"Zeigt den Profit pro Stunde an.", true)
			.en("Show Profit Per Hour", "Show the profit per hour.");
	public static final Option PROFIT_RECENT_DROPS = new Option(PROFIT_ENABLED, "profit_recent_drops", "Neue Drops hervorheben",
			"Färbt die Anzahl frisch erhaltener Items 10 Sekunden lang grün.", true)
			.en("Recent Drops", "Highlight the amount in green on recently gained items for 10 seconds.");
	public static final Option PROFIT_EXCLUDE_HIDDEN = new Option(PROFIT_ENABLED, "profit_exclude_hidden", "Ausgeblendete nicht mitrechnen",
			"Ausgeblendete Items zählen nicht zum Profit.", false)
			.en("Exclude Hidden", "Exclude hidden items in the total profit calculation.");
	public static final Option PROFIT_HIDE_OUTSIDE_INVENTORY = new Option(PROFIT_ENABLED, "profit_hide_outside_inventory", "Nur im Inventar zeigen",
			"Blendet den Tracker aus, solange kein Inventar offen ist.", false)
			.en("Hide outside Inventory", "Hide the tracker while no inventory is open.");

	// Bank-Wächter fürs Auto-Slayer
	public static final Option BANK_GUARD = new Option("bank_guard", "Profit-Tracker", "Bank-Wächter", "Bank-Wächter",
			"Zählt, was Auto-Slayer von deiner Bank abbucht, und warnt vor deinem Limit. Auto-Slayer abschalten musst du selbst "
					+ "bei Maddox, die Mod warnt nur.", true)
			.en("Bank Guard", "Counts what auto-slayer withdraws from your bank and warns you before your limit. You have to turn off "
					+ "auto-slayer yourself at Maddox, the mod only warns.");
	public static final Option BANK_LIMIT_SESSION = Option.number(BANK_GUARD, "bank_limit_session", "Limit pro Session (Mio.)",
			"Warnung, wenn Auto-Slayer seit dem Betreten des Servers so viele Millionen Coins von der Bank genommen hat. 0 = aus.", 50, 0, 10000)
			.en("Limit per Session (M)", "Warn when auto-slayer has taken this many million coins from the bank since you joined the server. 0 = off.");
	public static final Option BANK_LIMIT_DAY = Option.number(BANK_GUARD, "bank_limit_day", "Limit pro Tag (Mio.)",
			"Warnung, wenn Auto-Slayer heute so viele Millionen Coins von der Bank genommen hat. 0 = aus.", 200, 0, 10000)
			.en("Limit per Day (M)", "Warn when auto-slayer has taken this many million coins from the bank today. 0 = off.");
	public static final Option BANK_WARN_TITLE = new Option(BANK_GUARD, "bank_warn_title", "Warnung auf dem Bildschirm",
			"Zeigt bei 80 % und bei erreichtem Limit eine Meldung in der Bildschirmmitte.", true)
			.en("Warning on Screen", "Shows a message in the middle of the screen at 80 % and when the limit is reached.");
	public static final Option BANK_WARN_SOUND = new Option(BANK_GUARD, "bank_warn_sound", "Warnton",
			"Spielt bei 80 % und bei jeder Abbuchung über dem Limit einen Ton.", true)
			.en("Warning Sound", "Plays a sound at 80 % and on every withdrawal above the limit.");
	public static final Option BANK_TRACKER_LINE = new Option(BANK_GUARD, "bank_tracker_line", "Zeile im Profit-Tracker",
			"Zeigt im Profit-Tracker \"Von der Bank: … / Limit\".", true)
			.en("Line in Profit Tracker", "Shows \"From bank: … / limit\" in the profit tracker.");

	// Carries
	public static final Option CARRY_HUD = new Option("carry_hud", "Carries", "Anzeige", "Carry-HUD anzeigen",
			"Zeigt deine laufenden Carries auf dem Bildschirm: Fortschritt, bezahlt/offen, Kill-Zeiten, Zeit seit dem letzten Boss, "
					+ "Restzeit und ob der Kunde online ist. Verschieben unter \"Overlays verschieben\".", true)
			.en("Show Carry HUD", "Shows your running carries on screen: progress, paid/open, kill times, time since the last boss, "
					+ "remaining time and whether the customer is online. Move it with \"Move Overlays\".");
	public static final Option CARRY_DONE_ALERT = new Option("carry_done_alert", "Carries", "Warnungen", "Meldung bei fertigem Carry",
			"Meldung im Chat und auf dem Bildschirm mit Ton, wenn ein Auftrag erledigt ist.", true)
			.en("Alert When Carry Is Done", "Chat and screen message with sound when an order is finished.");
	public static final Option CARRY_PAY_WARNING = new Option("carry_pay_warning", "Carries", "Warnungen", "Zahlungs-Wächter",
			"Warnt, wenn ein Kunde mehr erledigte Bosse hat, als er bezahlt hat.", true)
			.en("Payment Guard", "Warns when a customer has more finished bosses than they paid for.");
	public static final Option CARRY_WRONG_TIER = new Option("carry_wrong_tier", "Carries", "Warnungen", "Falsches Tier erkennen",
			"Warnt, wenn ein Kunde ein anderes Tier spawnt als bestellt. Der Boss zählt dann nicht.", true)
			.en("Detect Wrong Tier", "Warns when a customer spawns a different tier than ordered. The boss is not counted then.");

	// Boss-Hilfen – alle Bosse
	private static final String BH = "Boss-Hilfen";
	public static final Option BH_HITBOX = new Option("bh_hitbox", BH, "Alle Bosse", "Hitbox des Bosses",
			"Zeichnet einen Rahmen genau um die Trefferfläche deines Slayer-Bosses (und seiner Dämonen und Welpen). "
					+ "So siehst du genau, wohin du zielen musst.", true)
			.en("Boss Hitbox", "Draws a frame exactly around the hitbox of your slayer boss (and its demons and pups), "
					+ "so you see exactly where to aim.");
	public static final Option BH_HIGHLIGHT = new Option("bh_highlight", BH, "Alle Bosse", "Eigenen Boss hervorheben",
			"Färbt deinen Boss leicht ein, auch durch Wände sichtbar. So verwechselst du ihn in vollen Lobbys nicht mit fremden Bossen.", true)
			.en("Highlight Own Boss", "Tints your boss slightly, visible through walls, so you don't mix it up with other bosses in full lobbies.");
	public static final Option BH_PHASE_HUD = new Option("bh_phase_hud", BH, "Alle Bosse", "Phasen-Anzeige",
			"Kleiner Kasten mit Boss, Leben, aktueller Phase und Timer. Verschieben unter \"Overlays verschieben\".", true)
			.en("Phase Display", "Small box with boss, health, current phase and timer. Move it with \"Move Overlays\".");
	public static final Option BH_PARTY = new Option("bh_party", BH, "Alle Bosse", "Auch Bosse deiner Party",
			"Die Hilfen gelten auch für Bosse von Party-Mitgliedern und Carry-Kunden, nicht nur für deinen eigenen. "
					+ "Fremde Bosse bekommen nie Hilfen.", true)
			.en("Party Bosses Too", "The helpers also apply to bosses of party members and carry customers, not only your own. "
					+ "Strangers' bosses never get helpers.");
	public static final Option BH_SOUND = new Option("bh_sound", BH, "Alle Bosse", "Warnton",
			"Spielt bei jeder Boss-Warnung (Beacon, Laser, Dagger, TNT …) einen kurzen Ton.", true)
			.en("Warning Sound", "Plays a short sound on every boss warning (beacon, laser, dagger, TNT …).");

	// Boss-Hilfen – Voidgloom Seraph
	public static final Option EMAN_BEACON = new Option("eman_beacon", BH, "Voidgloom Seraph", "Beacon (Yang Glyph)",
			"Meldung \"BEACON!\", Countdown bis zur Explosion und ein roter Rahmen mit Lichtstrahl um den Beacon, auch durch Wände sichtbar. "
					+ "So findest du ihn sofort.", true)
			.en("Beacon (Yang Glyph)", "\"BEACON!\" alert, countdown until it explodes and a red frame with a light beam around the beacon, "
					+ "visible through walls, so you find it instantly.");
	public static final Option EMAN_LASER = new Option("eman_laser", BH, "Voidgloom Seraph", "Laser-Phase",
			"Meldung, wenn der Boss unverwundbar wird und Laser schießt, mit Timer. Und eine Meldung, sobald du wieder Schaden machen kannst.", true)
			.en("Laser Phase", "Alert when the boss becomes invulnerable and shoots lasers, with a timer, and an alert as soon as you can deal damage again.");
	public static final Option EMAN_HITS = new Option("eman_hits", BH, "Voidgloom Seraph", "Hitshield-Treffer",
			"Zeigt unter dem Fadenkreuz groß an, wie viele Treffer bis zum Brechen des Schilds noch fehlen.", true)
			.en("Hit Shield Hits", "Shows big below the crosshair how many hits are left until the shield breaks.");
	public static final Option EMAN_HEADS = new Option("eman_heads", BH, "Voidgloom Seraph", "Totenköpfe (Nukekubi)",
			"Hebt die schwebenden Köpfe hervor, die du wegschlagen musst, und zählt sie.", true)
			.en("Skulls (Nukekubi)", "Highlights the floating heads you have to hit away and counts them.");

	// Boss-Hilfen – Inferno Demonlord
	public static final Option BLAZE_DAGGER = new Option("blaze_dagger", BH, "Inferno Demonlord", "Dagger-Wechsel",
			"Große Meldung, wenn der Boss die Attunement wechselt (Ashen, Spirit, Auric, Crystal), mit passendem Dagger und Modus. "
					+ "Bleibt unter dem Fadenkreuz stehen und wird rot, wenn du den falschen Dagger hältst.", true)
			.en("Dagger Switch", "Big alert when the boss changes its attunement (Ashen, Spirit, Auric, Crystal), with the matching dagger "
					+ "and mode. Stays below the crosshair and turns red if you hold the wrong dagger.");
	public static final Option BLAZE_PILLAR = new Option("blaze_pillar", BH, "Inferno Demonlord", "Feuersäule",
			"Meldung, wenn eine Feuersäule erscheint, und Countdown bis zur Explosion.", true)
			.en("Fire Pillar", "Alert when a fire pillar appears and a countdown until it explodes.");
	public static final Option BLAZE_DEMONS = new Option("blaze_demons", BH, "Inferno Demonlord", "Dämonen-Phase",
			"Meldung, wenn Quazii oder Typhoeus erscheinen, mit ihrer Attunement.", true)
			.en("Demon Phase", "Alert when Quazii or Typhoeus appear, with their attunement.");

	// Boss-Hilfen – Revenant Horror
	public static final Option REV_THERMO = new Option("rev_thermo", BH, "Revenant Horror", "Thermonuclear (T5)",
			"Warnung, wenn der Atoned Horror seine große Explosion auflädt.", true)
			.en("Thermonuclear (T5)", "Warning when the Atoned Horror charges up its big explosion.");
	public static final Option REV_TNT = new Option("rev_tnt", BH, "Revenant Horror", "TNT-Warnung",
			"Meldung und roter Rahmen um geworfenes TNT, mit Zeit bis zur Explosion.", true)
			.en("TNT Warning", "Alert and red frame around thrown TNT, with the time until it explodes.");
	public static final Option REV_ENRAGE = new Option("rev_enrage", BH, "Revenant Horror", "Enrage",
			"Meldung, wenn der Boss wütend wird (ab T3).", true)
			.en("Enrage", "Alert when the boss enrages (T3 and up).");

	// Boss-Hilfen – Sven Packmaster
	public static final Option SVEN_PUPS = new Option("sven_pups", BH, "Sven Packmaster", "Welpen-Phase",
			"Meldung, wenn der Boss unverwundbar wird und Welpen ruft. Die Welpen werden hervorgehoben und gezählt.", true)
			.en("Pup Phase", "Alert when the boss becomes invulnerable and calls its pups. The pups are highlighted and counted.");
	public static final Option SVEN_POSSESSED = new Option("sven_possessed", BH, "Sven Packmaster", "Besetzter Chief (T5)",
			"Zeigt beim Packmaster Soul, in welchem Alpha-Chief der Boss steckt: grüner Rahmen und \"TÖTEN\" am richtigen Wolf, "
					+ "rote Rahmen an den anderen. Meldung bei richtigem Kill (Boss verwundbar) und bei falschem Kill (Spectrerush).", true)
			.en("Possessed Chief (T5)", "Shows which Alpha Chief the Packmaster Soul is inside: green frame and \"KILL\" on the right wolf, "
					+ "red frames on the others. Alert on a correct kill (boss vulnerable) and on a wrong kill (Spectrerush).");

	// Boss-Hilfen – Tarantula Broodfather
	public static final Option TARA_SPIDERS = new Option("tara_spiders", BH, "Tarantula Broodfather", "Kleine Spinnen hervorheben",
			"Rahmen um die kleinen Spinnen, die der Boss spawnt.", true)
			.en("Highlight Small Spiders", "Frame around the small spiders the boss spawns.");
	public static final Option TARA_EGGS = new Option("tara_eggs", BH, "Tarantula Broodfather", "Eier hervorheben",
			"Auffälliger oranger Rahmen um die Eier, die der Boss legt, auch durch Wände sichtbar, und eine Meldung, wenn neue erscheinen.", true)
			.en("Highlight Eggs", "Bright orange frame around the eggs the boss lays, visible through walls, and an alert when new ones appear.");

	// Boss-Hilfen – Riftstalker Bloodfiend
	// Beta: im Spiel noch nicht getestet (Stand Dez. 2026), Rückmeldungen von Spielern erwünscht
	private static final String VAMP_GROUP = "Riftstalker Bloodfiend (Beta)";
	private static final String BETA_DE = " Beta: noch nicht im Spiel getestet, Hinweise können fehlen oder falsch sein.";
	private static final String BETA_EN = " Beta: not tested in game yet, alerts may be missing or wrong.";
	public static final Option VAMP_TWINCLAWS = new Option("vamp_twinclaws", BH, VAMP_GROUP, "Twinclaws",
			"Meldung, wann du Holy Ice benutzen musst." + BETA_DE, true)
			.en("Twinclaws", "Alert when you have to use Holy Ice." + BETA_EN);
	public static final Option VAMP_STAKE = new Option("vamp_stake", BH, VAMP_GROUP, "Steak Stake",
			"Meldung \"STAKE!\", sobald der Boss tief genug ist, dass du ihn mit dem Pflock erledigen kannst." + BETA_DE, true)
			.en("Steak Stake", "\"STAKE!\" alert as soon as the boss is low enough to finish it with the stake." + BETA_EN);
	public static final Option VAMP_ICHOR = new Option("vamp_ichor", BH, VAMP_GROUP, "Ichor und Mania",
			"Meldung, wenn Ichor oder Mania aktiv werden." + BETA_DE, true)
			.en("Ichor and Mania", "Alert when Ichor or Mania become active." + BETA_EN);

	// Verkaufs-Assistent
	public static final Option SELL_TOOLTIP = new Option("sell_tooltip", "Profit-Tracker", "Verkaufs-Assistent", "Verkaufswege im Tooltip",
			"Zeigt im Tooltip von Slayer-Drops, wo du sie verkaufen kannst (Bazaar, Auktionshaus, NPC) und was nach Steuern "
					+ "übrig bleibt. Ausschalten, wenn du Mods wie SkyHanni oder Skyblocker nutzt, die selbst Preise im Tooltip anzeigen.", true)
			.en("Selling Options in Tooltip", "Shows in the tooltip of slayer drops where you can sell them (bazaar, auction house, NPC) "
					+ "and what is left after taxes. Turn off if you use mods like SkyHanni or Skyblocker that show prices in tooltips themselves.");
	public static final Option SELL_PRICE_WARNING = new Option("sell_price_warning", "Profit-Tracker", "Verkaufs-Assistent", "Warnung bei Preisabfall",
			"Warnt im Chat, wenn der Preis eines Slayer-Drops in deinem Inventar innerhalb von 6 Stunden um mehr als 15 % fällt.", true)
			.en("Price Drop Warning", "Warns in chat when the price of a slayer drop in your inventory falls by more than 15 % within 6 hours.");

	// Seltene Drops (wie Skyblocker "Rare Drop Effects")
	public static final Option RARE_DROP_EFFECTS = new Option("rare_drop_effects", "Profit-Tracker", "Seltene Drops", "Effekte bei seltenen Drops",
			"Bei seltenen Drops (Scythe Blade, Shredded Sinew, Severed Hand, Warden Heart, Overflux Capacitor, Judgement Core, "
					+ "Archfiend Dice …) fliegt das Item in den Bildschirm.", true)
			.en("Rare Drop Effects", "On rare drops (Scythe Blade, Shredded Sinew, Severed Hand, Warden Heart, Overflux Capacitor, "
					+ "Judgement Core, Archfiend Dice …) the item flies onto your screen.");
	public static final Option RARE_DROP_ANIMATION = new Option(RARE_DROP_EFFECTS, "rare_drop_animation", "Item-Animation",
			"Das Item fliegt wie beim Totem der Unsterblichkeit in die Bildschirmmitte, mit Partikeln um dich herum.", true)
			.en("Item Animation", "The item flies into the middle of the screen like a Totem of Undying, with particles around you.");
	public static final Option RARE_DROP_TITLE = new Option(RARE_DROP_EFFECTS, "rare_drop_title", "Name und Wert",
			"Zeigt Name und Preis des Items auf dem Bildschirm an.", true)
			.en("Name and Value", "Shows the item's name and price on screen.");
	public static final Option RARE_DROP_CHAT = new Option(RARE_DROP_EFFECTS, "rare_drop_chat", "Im Chat",
			"Chat-Nachricht mit Name und Preis des Items.", true)
			.en("In Chat", "Chat message with the item's name and price.");
	public static final Option RARE_DROP_SOUND = new Option(RARE_DROP_EFFECTS, "rare_drop_sound", "Sound",
			"Spielt den \"Challenge geschafft\"-Ton.", true)
			.en("Sound", "Plays the \"challenge complete\" sound.");

	public static final Option PROFIT_REVENANT_GRAVEYARD = new Option("profit_revenant_graveyard", "Profit-Tracker", "Gebiete", "Revenant im Graveyard",
			"Der Revenant-Tracker zählt auch im Graveyard.", true)
			.en("Revenant in Graveyard", "The Revenant tracker also counts inside the Graveyard.");
	public static final Option PROFIT_VOIDGLOOM_NEST = new Option("profit_voidgloom_nest", "Profit-Tracker", "Gebiete", "Voidgloom im Dragon's Nest",
			"Der Voidgloom-Tracker zählt auch im Dragon's Nest.", false)
			.en("Voidgloom in Dragon's Nest", "The Voidgloom tracker also counts inside the Dragon's Nest.");
	public static final Option PROFIT_VOIDGLOOM_EVERYWHERE = new Option("profit_voidgloom_everywhere", "Profit-Tracker", "Gebiete", "Voidgloom überall im End",
			"Der Voidgloom-Tracker zählt auch außerhalb von Void Sepulture und Zealot Bruiser Hideout.", true)
			.en("Voidgloom Everywhere", "The Voidgloom tracker also counts outside of Void Sepulture and Zealot Bruiser Hideout.");

	// Allgemein
	public static final Option PACK_FONT = new Option("pack_font", "Allgemein", "Darstellung", "Schrift",
			"Mod-Schrift (Inter) oder die Schrift aus deinem Texturepaket. Gilt für das Menü, die Meldungen und das HUD.",
			false, "Mod-Schrift", "Texturepaket")
			.en("Font", "Mod font (Inter) or the font of your resource pack. Applies to the menu, alerts and the HUD.", "Mod font", "Resource pack");

	// HUD – Slayer-HUD
	public static final Option HUD = new Option("hud_enabled", "HUD", "Slayer-HUD", "Slayer-HUD anzeigen",
			"Zeigt deine aktuelle Slayer-Quest dauerhaft auf dem Bildschirm an.", true)
			.en("Show Slayer HUD", "Permanently shows your current slayer quest on screen.");
	public static final Option HUD_TITLE = new Option(HUD, "hud_title", "Slayer-Typ und Tier",
			"Überschrift, z. B. \"Revenant Horror IV\".", true)
			.en("Slayer Type and Tier", "Heading, e.g. \"Revenant Horror IV\".");
	public static final Option HUD_STATUS = new Option(HUD, "hud_status", "Status",
			"Mobs töten, Boss bald!, Boss lebt oder Quest abholen.", true)
			.en("Status", "Kill mobs, Boss soon!, Boss alive or Claim quest.");
	public static final Option HUD_PROGRESS = new Option(HUD, "hud_progress", "Fortschritt",
			"Quest-Fortschritt als Zahl mit Prozent, z. B. \"1.840 / 2.400 XP (77 %)\".", true)
			.en("Progress", "Quest progress as a number with percentage, e.g. \"1,840 / 2,400 XP (77 %)\".");
	public static final Option HUD_BAR = new Option(HUD, "hud_bar", "Fortschrittsbalken",
			"Balken unter dem Fortschritt, wird ab der \"Boss spawnt gleich\"-Grenze gelb.", true)
			.en("Progress Bar", "Bar below the progress, turns yellow once the boss is about to spawn.");
	public static final Option HUD_LAST_KILL = new Option(HUD, "hud_last_kill", "Letzter Kill",
			"Kill-Zeit deines letzten Slayer-Bosses.", true)
			.en("Last Kill", "Kill time of your last slayer boss.");
	public static final Option HUD_BEST_KILL = new Option(HUD, "hud_best_kill", "Bestzeit",
			"Deine schnellste Kill-Zeit für das aktuelle Tier (braucht \"Kill-Zeiten speichern\").", true)
			.en("Personal Best", "Your fastest kill time for the current tier (needs \"Save Kill Times\").");
	public static final Option HUD_BACKGROUND =new Option("hud_background", "HUD", "Slayer-HUD", "Aussehen",
			"Halbtransparenter dunkler Kasten oder nur Text mit Schatten. Gilt auch für den Boss-Timer.",
			true, "Nur Text", "Hintergrund", HUD)
			.en("Appearance", "Semi-transparent dark box or text with shadow only. Also applies to the boss timer.", "Text only", "Background");

	// HUD – Boss-Timer
	public static final Option BOSS_TIMER = new Option("boss_timer", "HUD", "Boss-Timer", "Boss-Timer anzeigen",
			"Läuft, solange dein Slayer-Boss lebt, und zeigt danach kurz die Kill-Zeit.", true)
			.en("Show Boss Timer", "Runs while your slayer boss is alive and briefly shows the kill time afterwards.");
	public static final Option TIMER_QUEST_TIME = new Option(BOSS_TIMER, "timer_quest_time", "Quest-Gesamtzeit",
			"Zeigt im Boss-Timer zusätzlich die Zeit seit dem Quest-Start (Mobs + Boss).", false)
			.en("Total Quest Time", "Also shows the time since the quest started (mobs + boss) in the boss timer.");

	// HUD – RNG-Meter
	public static final Option RNG_HUD = new Option("rng_hud", "HUD", "RNG-Meter", "RNG-Meter anzeigen",
			"Zeigt das gewählte RNG-Meter-Item mit Fortschritt und wie viele Bosse, wie viel Zeit und welche Spawn-Kosten "
					+ "es noch bis zum Drop sind. Einmal das RNG-Meter bei Maddox öffnen, damit die Mod das Item kennt.", true)
			.en("Show RNG Meter", "Shows the selected RNG meter item with progress and how many bosses, how much time and which "
					+ "spawn costs are left until the drop. Open the RNG meter at Maddox once so the mod knows the item.");
	public static final Option RNG_VALUE = new Option(RNG_HUD, "rng_value", "Wert des Items",
			"Zeigt den aktuellen Preis des gewählten Items (Preisquelle wie im Profit-Tracker).", true)
			.en("Item Value", "Shows the current price of the selected item (same price source as the profit tracker).");
	public static final Option RNG_TOOLTIP = new Option("rng_tooltip", "HUD", "RNG-Meter", "Planer im RNG-Meter-Menü",
			"Ergänzt im RNG-Meter-Menü bei Maddox jedes Item um Bosse, Zeit und Spawn-Kosten bis zum Drop, "
					+ "damit du die Items vergleichen kannst.", true)
			.en("Planner in RNG Meter Menu", "Adds bosses, time and spawn costs until the drop to every item in Maddox's "
					+ "RNG meter menu, so you can compare the items.");

	// Kill-Zeiten
	public static final Option KILL_STATS = new Option("kill_stats", "Statistik", "Kill-Zeiten", "Kill-Zeiten speichern",
			"Speichert jede Kill-Zeit pro Slayer und Tier: Bestzeit, Durchschnitt, Median und die letzten 50 Kills.", true)
			.en("Save Kill Times", "Saves every kill time per slayer and tier: personal best, average, median and the last 50 kills.");
	public static final Option KILL_CHAT_COMPARE = new Option(KILL_STATS, "kill_chat_compare", "Vergleich in der Kill-Nachricht",
			"Hängt an die Chat-Nachricht \"Boss besiegt\" deine Bestzeit und deinen Durchschnitt (letzte 50) an.", true)
			.en("Compare in Kill Message", "Adds your personal best and your average (last 50) to the \"Boss killed\" chat message.");
	public static final Option KILL_PB_CHAT = new Option("kill_pb_chat", "Statistik", "Neue Bestzeit", "Im Chat",
			"Schreibt eine Nachricht, wenn du eine neue Bestzeit aufstellst.", true, null, null, KILL_STATS)
			.en("In Chat", "Sends a message when you set a new personal best.");
	public static final Option KILL_PB_TITLE = new Option("kill_pb_title", "Statistik", "Neue Bestzeit", "Auf dem Bildschirm",
			"Zeigt \"Neue Bestzeit!\" in der Bildschirmmitte an.", true, null, null, KILL_STATS)
			.en("On Screen", "Shows \"New personal best!\" in the middle of the screen.");
	public static final Option LUCK_ENABLED =new Option("luck_enabled", "Statistik", "Glücks-Meter", "Glücks-Meter",
			"Zählt Bosse und seltene Drops und vergleicht sie mit den erwarteten Drops (Chancen aus dem RNG-Meter-Menü, "
					+ "einmal pro Slayer öffnen). Ansehen auf der Startseite unter „Glücks-Meter“.", true)
			.en("Luck Meter", "Counts bosses and rare drops and compares them with the expected drops (chances from the RNG meter "
					+ "menu, open it once per slayer). View it on the home screen under \"Luck Meter\".");
	public static final Option KILL_PB_SOUND =new Option("kill_pb_sound", "Statistik", "Neue Bestzeit", "Sound",
			"Spielt einen Ton bei einer neuen Bestzeit.", true, null, null, KILL_STATS)
			.en("Sound", "Plays a sound on a new personal best.");

	// Meldungen – Chat
	public static final Option CHAT_QUEST_START = new Option("chat_quest_start", "Meldungen", "Chat", "Quest gestartet",
			"Schreibt eine Nachricht in den Chat, wenn du eine Slayer-Quest startest.", true)
			.en("Quest Started", "Sends a chat message when you start a slayer quest.");
	public static final Option CHAT_SPAWN_SOON = new Option("chat_spawn_soon", "Meldungen", "Chat", "Boss spawnt gleich",
			"Schreibt eine Nachricht, sobald der Quest-Fortschritt bei 85 % liegt.", true)
			.en("Boss Spawning Soon", "Sends a message once the quest progress reaches 85 %.");
	public static final Option CHAT_SPAWN = new Option("chat_spawn", "Meldungen", "Chat", "Boss gespawnt",
			"Schreibt eine Nachricht, wenn dein Slayer-Boss erscheint.", true)
			.en("Boss Spawned", "Sends a message when your slayer boss spawns.");
	public static final Option CHAT_KILL = new Option("chat_kill", "Meldungen", "Chat", "Boss besiegt",
			"Schreibt eine Nachricht mit der Kill-Zeit, wenn dein Slayer-Boss besiegt wurde.", true)
			.en("Boss Killed", "Sends a message with the kill time when your slayer boss was killed.");
	public static final Option CHAT_COCOON = new Option("chat_cocoon", "Meldungen", "Chat", "Cocoon",
			"Schreibt eine Nachricht, wenn ein Boss oder Mob cocooned wurde (Primordial Belt / Bloodshot).", true)
			.en("Cocoon", "Sends a message when a boss or mob was cocooned (Primordial Belt / Bloodshot).");

	// Meldungen – Bildschirm
	public static final Option TITLE_SPAWN_SOON = new Option("title_spawn_soon", "Meldungen", "Bildschirm", "Boss spawnt gleich",
			"Zeigt \"Boss spawnt gleich!\" in der Bildschirmmitte an.", true)
			.en("Boss Spawning Soon", "Shows \"Boss spawning soon!\" in the middle of the screen.");
	public static final Option TITLE_SPAWN = new Option("title_spawn", "Meldungen", "Bildschirm", "Boss gespawnt",
			"Zeigt \"Boss gespawnt!\" in der Bildschirmmitte an.", true)
			.en("Boss Spawned", "Shows \"Boss spawned!\" in the middle of the screen.");
	public static final Option TITLE_KILL = new Option("title_kill", "Meldungen", "Bildschirm", "Boss besiegt",
			"Zeigt \"Boss besiegt!\" mit der Kill-Zeit in der Bildschirmmitte an.", true)
			.en("Boss Killed", "Shows \"Boss killed!\" with the kill time in the middle of the screen.");
	public static final Option TITLE_COCOON = new Option("title_cocoon", "Meldungen", "Bildschirm", "Cocoon",
			"Zeigt \"Boss cocooned!\" in der Bildschirmmitte an.", true)
			.en("Cocoon", "Shows \"Boss cocooned!\" in the middle of the screen.");
	public static final Option COCOON_MOBS = new Option("cocoon_mobs", "Meldungen", "Cocoon", "Auch normale Mobs",
			"Meldet auch normale Mobs, die cocooned wurden (Bloodshot-Reforge), nicht nur Slayer-Bosse.", true)
			.en("Normal Mobs Too", "Also reports normal mobs that were cocooned (Bloodshot reforge), not only slayer bosses.");

	// Sounds
	public static final Option SOUND_SPAWN_SOON = new Option("sound_spawn_soon", "Sounds", "Boss", "Sound: Boss spawnt gleich",
			"Spielt einen leisen Ton, kurz bevor dein Slayer-Boss erscheint.", false)
			.en("Sound: Boss Spawning Soon", "Plays a quiet sound shortly before your slayer boss spawns.");
	public static final Option SOUND_SPAWN = new Option("sound_spawn", "Sounds", "Boss", "Sound: Boss gespawnt",
			"Spielt einen Ton, wenn dein Slayer-Boss erscheint.", true)
			.en("Sound: Boss Spawned", "Plays a sound when your slayer boss spawns.");
	public static final Option SOUND_COCOON = new Option("sound_cocoon", "Sounds", "Cocoon", "Sound: Cocoon",
			"Spielt einen Ton, wenn ein Boss oder Mob cocooned wurde.", true)
			.en("Sound: Cocoon", "Plays a sound when a boss or mob was cocooned.");

	// Debug
	public static final Option DEBUG = new Option("debug_messages", "Debug", "Entwicklung", "Debug-Log",
			"Schreibt alle Chat-Nachrichten bereinigt ins Log (latest.log). Hilft beim Anpassen der Erkennung.", false)
			.en("Debug Log", "Writes all chat messages (cleaned) to the log (latest.log). Helps with tuning the detection.");

	public static final List<Option> ALL = List.of(
			PACK_FONT,
			HUD, HUD_TITLE, HUD_STATUS, HUD_PROGRESS, HUD_BAR, HUD_LAST_KILL, HUD_BEST_KILL, HUD_BACKGROUND,
			BOSS_TIMER, TIMER_QUEST_TIME,
			RNG_HUD, RNG_VALUE, RNG_TOOLTIP,
			PROFIT_ENABLED, PROFIT_AFK_TIMEOUT, PROFIT_SHOW_UPTIME, PROFIT_ONLY_SESSION_UPTIME, PROFIT_PER_HOUR, PROFIT_RECENT_DROPS,
			PROFIT_EXCLUDE_HIDDEN, PROFIT_HIDE_OUTSIDE_INVENTORY,
			RARE_DROP_EFFECTS, RARE_DROP_ANIMATION, RARE_DROP_TITLE, RARE_DROP_CHAT, RARE_DROP_SOUND,
			SELL_TOOLTIP, SELL_PRICE_WARNING,
			CARRY_HUD, CARRY_DONE_ALERT, CARRY_PAY_WARNING, CARRY_WRONG_TIER,
			BH_HITBOX, BH_HIGHLIGHT, BH_PHASE_HUD, BH_PARTY, BH_SOUND,
			EMAN_BEACON, EMAN_LASER, EMAN_HITS, EMAN_HEADS,
			BLAZE_DAGGER, BLAZE_PILLAR, BLAZE_DEMONS,
			REV_THERMO, REV_TNT, REV_ENRAGE,
			SVEN_PUPS, SVEN_POSSESSED,
			TARA_SPIDERS, TARA_EGGS,
			VAMP_TWINCLAWS, VAMP_STAKE, VAMP_ICHOR,
			BANK_GUARD, BANK_LIMIT_SESSION, BANK_LIMIT_DAY, BANK_WARN_TITLE, BANK_WARN_SOUND, BANK_TRACKER_LINE,
			PROFIT_REVENANT_GRAVEYARD, PROFIT_VOIDGLOOM_NEST, PROFIT_VOIDGLOOM_EVERYWHERE,
			KILL_STATS, KILL_CHAT_COMPARE, KILL_PB_CHAT, KILL_PB_TITLE, KILL_PB_SOUND, LUCK_ENABLED,
			CHAT_QUEST_START, CHAT_SPAWN_SOON, CHAT_SPAWN, CHAT_KILL, CHAT_COCOON,
			TITLE_SPAWN_SOON, TITLE_SPAWN, TITLE_KILL, TITLE_COCOON, COCOON_MOBS,
			SOUND_SPAWN_SOON, SOUND_SPAWN, SOUND_COCOON,
			DEBUG
	);
}
