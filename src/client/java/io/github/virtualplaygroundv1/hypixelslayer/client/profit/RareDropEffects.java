package io.github.virtualplaygroundv1.hypixelslayer.client.profit;

import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerOptions;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.AlertHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Seltene Drops wie bei Skyblocker ("Special Effects → Rare Drop Effects"): Bei bestimmten Items fliegt das Item
 * mit der Totem-Animation in den Bildschirm, dazu Partikel, ein Sound, Name und Wert.
 * Ausgelöst durch Hypixels Chat-Meldung "CRAZY RARE DROP! (Scythe Blade) (+109 Magic Find)".
 * Item-Liste übernommen aus Skyblocker (RareDropSpecialEffects), https://github.com/SkyblockerMod/Skyblocker
 */
public final class RareDropEffects {
	private RareDropEffects() {}

	private static final Pattern DROP = Pattern.compile(
			// Zwischen Zahl und "Magic Find" steht Hypixels Symbol aus der eigenen Schrift (z. B. U+E01A) oder ✯
			"^(?!.*:)(?<rarity>RARE|VERY RARE|CRAZY RARE|INSANE) DROP!\\s+\\(?(?:\\d+x )?(?<item>[^()]+?)\\)?(?:\\s+\\(\\+\\d+%?[^)]*?Magic Find\\))?$");

	/** Anzeigename im Chat → NEU-Name. */
	public static final Map<String, String> ITEMS = new LinkedHashMap<>();
	static {
		// Nur Slayer-Drops (geprüft gegen die Slayer-Liste im SkyHanni-Repo, SlayerProfitTrackerItems.json)
		// Revenant Horror
		ITEMS.put("Scythe Blade", "SCYTHE_BLADE");
		ITEMS.put("Shredded Sinew", "SHARD_OF_THE_SHREDDED");
		ITEMS.put("Severed Hand", "SEVERED_HAND");
		ITEMS.put("Warden Heart", "WARDEN_HEART");
		// Tarantula Broodfather
		ITEMS.put("Shriveled Wasp", "SHRIVELED_WASP");
		ITEMS.put("Digested Mosquito", "DIGESTED_MOSQUITO");
		ITEMS.put("Ensnared Snail", "ENSNARED_SNAIL");
		ITEMS.put("Primordial Eye", "PRIMORDIAL_EYE");
		// Sven Packmaster
		ITEMS.put("Overflux Capacitor", "OVERFLUX_CAPACITOR");
		// Neu mit Sven Tier V (SkyBlock 0.28, Dez. 2026; Wiki-Droptabelle, alle ≤ 0,15 %)
		ITEMS.put("Ever Regenerating Heart", "EVER_REGENERATING_HEART");
		ITEMS.put("Nature Spirit", "NATURE_SPIRIT");
		ITEMS.put("Pointy Eye", "POINTY_EYE");
		ITEMS.put("Soul of the Omega", "SOUL_OF_THE_OMEGA");
		ITEMS.put("Plasma Nucleus", "PLASMA_NUCLEUS");
		// Voidgloom Seraph
		ITEMS.put("Judgement Core", "JUDGEMENT_CORE");
		// Chat "CRAZY RARE DROP! (End Stone Idol)", Item-ID laut Profit-Tracker ENDSTONE_IDOL (gemessen 2026-12-10)
		ITEMS.put("End Stone Idol", "ENDSTONE_IDOL");
		// Inferno Demonlord
		ITEMS.put("High Class Archfiend Dice", "HIGH_CLASS_ARCHFIEND_DICE");
	}

	/**
	 * Dyes der Slayer-Bosse (SkyHanni-Repo) und der Monster in den Slayer-Gebieten (Hypixel-Wiki):
	 * Matcha (Revenant), Brick Red (Tarantula), Celeste (Sven), Byzantium (Voidgloom), Flame und Cyclamen (Inferno),
	 * Sangria (Riftstalker); Cyclamen auch von Spinnen der Burning Desert, Pearlescent von Monstern im End.
	 * Hypixel meldet sie mit "WOW! [MVP+] Name found a Matcha Dye #123!".
	 */
	public static final java.util.Set<String> DYES = java.util.Set.of(
			"DYE_MATCHA", "DYE_BRICK_RED", "DYE_CELESTE", "DYE_BYZANTIUM", "DYE_FLAME", "DYE_CYCLAMEN", "DYE_SANGRIA",
			"DYE_PEARLESCENT");
	private static final Pattern DYE_DROP = Pattern.compile(
			"^WOW! (?:\\[[A-Z+]+] )?(?<player>[A-Za-z0-9_]+) found (?:a|an) (?<dye>[A-Za-z ]+ Dye)(?: #[\\d,]+)?!$");

	/** Pets: "PET DROP! Phoenix (+168% ✯ Magic Find)". Wert = NEU-Name für den Preis (legendär). */
	public static final Map<String, String> PETS = Map.of("Phoenix", "PHOENIX;4");
	private static final Pattern PET_DROP = Pattern.compile("^PET DROP! (?:[A-Z]+ )?(?<pet>[^(]+?)(?:\\s+\\(.*\\))?$");

	/** Effekt wartet auf das Item im Inventar (kommt oft erst kurz nach der Chat-Meldung an). */
	private static String pendingId = null;
	private static String pendingName = null;
	private static int pendingTicks = 0;

	public static void onChat(String clean) {
		String line = clean.trim();
		Matcher dye = DYE_DROP.matcher(line);
		if (dye.matches()) {
			Minecraft mc = Minecraft.getInstance();
			if (mc.player == null || !dye.group("player").equals(mc.player.getName().getString())) return;
			String name = dye.group("dye");
			String id = "DYE_" + name.substring(0, name.length() - " Dye".length()).trim().toUpperCase(java.util.Locale.ROOT).replace(' ', '_');
			if (!DYES.contains(id)) return;
			SlayerQuestApi.debug("Dye-Drop: " + name + " (" + id + ")");
			trigger(id, name);
			return;
		}
		Matcher pet = PET_DROP.matcher(line);
		if (pet.matches()) {
			String name = pet.group("pet").trim();
			String id = PETS.get(name);
			if (id == null) return;
			SlayerQuestApi.debug("Pet-Drop: " + name);
			trigger(id, name);
			return;
		}
		Matcher m = DROP.matcher(line);
		if (!m.matches()) return;
		String name = m.group("item").trim();
		String id = ITEMS.get(name);
		if (id == null) return;
		SlayerQuestApi.debug("Seltener Drop: " + name + " (" + m.group("rarity") + ")");
		trigger(id, name);
	}

	/** Startet den Effekt (auch für /slayer test drop). */
	public static void trigger(String id, String name) {
		if (!SlayerConfig.get(SlayerOptions.RARE_DROP_EFFECTS)) return;
		double price = SkyblockItems.getPrice(id, SlayerProfitTracker.priceSource());
		String value = price > 0 ? Format.fixedShort(price) + " Coins" : "";
		if (SlayerConfig.active(SlayerOptions.RARE_DROP_CHAT)) {
			SlayerTracker.chat(Component.literal(io.github.virtualplaygroundv1.hypixelslayer.client.Lang.t("Seltener Drop: ", "Rare drop: "))
					.withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD)
					.append(Component.literal(name).withStyle(s -> s.withBold(false).withColor(ChatFormatting.WHITE)))
					.append(Component.literal(value.isEmpty() ? "" : " (" + Format.fixedShort(price) + ")")
							.withStyle(s -> s.withBold(false).withColor(ChatFormatting.GOLD))));
		}
		if (SlayerConfig.active(SlayerOptions.RARE_DROP_TITLE)) {
			AlertHud.showImportant(name, value, SlayerOptions.alertColor(SlayerOptions.RARE_DROP_COLOR, AlertHud.COLOR_COCOON));
		}
		if (SlayerConfig.active(SlayerOptions.RARE_DROP_SOUND)) {
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f));
		}
		if (SlayerConfig.active(SlayerOptions.RARE_DROP_ANIMATION)) {
			pendingId = id;
			pendingName = name;
			pendingTicks = 0;
		}
	}

	/** Jeden Tick: Item im Inventar suchen und die Animation abspielen; nach 2 s mit Ersatz-Symbol. */
	public static void tick(Minecraft mc) {
		if (pendingId == null || mc.player == null) return;
		ItemStack stack = null;
		// Pets: Seltenheit hinter dem ";" kann abweichen, daher nur den Namen vergleichen
		String base = pendingId.contains(";") && PETS.containsValue(pendingId) ? pendingId.substring(0, pendingId.indexOf(';') + 1) : null;
		for (ItemStack s : mc.player.getInventory().getNonEquipmentItems()) {
			String id = SkyblockItems.internalName(s);
			if (id == null) continue;
			if (base != null ? id.startsWith(base) : pendingId.equals(id)) {
				stack = s.copyWithCount(1);
				break;
			}
		}
		if (stack == null && ++pendingTicks < 40) return;
		if (stack == null) {
			// Item ging in die Sacks oder ist nicht im Inventar: Ersatz-Symbol mit dem Namen
			stack = new ItemStack(Items.NETHER_STAR);
			stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(pendingName));
		}
		SlayerQuestApi.debug("Drop-Animation: " + pendingName + (pendingTicks >= 40 ? " (Ersatz-Symbol)" : ""));
		mc.gameRenderer.displayItemActivation(stack);
		mc.particleEngine.createTrackingEmitter(mc.player, ParticleTypes.SCRAPE, 30);
		pendingId = null;
		pendingName = null;
	}
}
