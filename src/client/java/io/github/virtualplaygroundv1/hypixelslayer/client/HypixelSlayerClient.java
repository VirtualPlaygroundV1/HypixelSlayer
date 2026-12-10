package io.github.virtualplaygroundv1.hypixelslayer.client;

import io.github.virtualplaygroundv1.hypixelslayer.client.config.SlayerConfig;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerHistoryScreen;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerHomeScreen;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerHudEditorScreen;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerKillStatsScreen;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.KillStats;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.CocoonStats;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.LuckStats;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerCocoonScreen;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerLuckScreen;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerLevelScreen;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerLevels;
import io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerSettingsScreen;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.AlertHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.hud.SlayerHud;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.RngMeter;
import io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SlayerTracker;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.ItemAddManager;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.ProfitTrackerScreenHook;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.PurseApi;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.RareDropEffects;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SkyblockItems;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerProfitTracker;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.SlayerQuestApi;
import io.github.virtualplaygroundv1.hypixelslayer.client.profit.UsedItemTracker;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

import java.util.function.Supplier;

public class HypixelSlayerClient implements ClientModInitializer {
	/** Bildschirm, der im nächsten Tick geöffnet wird (der Chat schließt sich erst nach dem Befehl). */
	private static Supplier<Screen> pendingScreen;

	@Override
	public void onInitializeClient() {
		SlayerConfig.load();
		SlayerProfitTracker.load();
		RngMeter.load();
		KillStats.load();
		io.github.virtualplaygroundv1.hypixelslayer.client.slayer.TimeAnalysis.load();
		CocoonStats.load();
		LuckStats.load();
		SlayerLevels.load();
		io.github.virtualplaygroundv1.hypixelslayer.client.profit.BankGuard.load();
		io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.load();
		// RNG-Planer: Bosse, Zeit und Kosten im Tooltip der Items im RNG-Meter-Menü
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> RngMeter.appendTooltip(stack, lines));
		// Verkaufs-Assistent: Verkaufswege unter Slayer-Drops
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) ->
				io.github.virtualplaygroundv1.hypixelslayer.client.profit.SellAssistant.appendTooltip(stack, lines));
		SkyblockItems.start();
		io.github.virtualplaygroundv1.hypixelslayer.client.slayer.MayorInfo.start();
		// Server verlassen oder Spiel beenden: Session beenden und in der Profit-Historie speichern
		// (kommt im Netzwerk-Thread an → im Spiel-Thread ausführen)
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(SlayerProfitTracker::onDisconnect));
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> SlayerProfitTracker.onDisconnect());

		// Befehle
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> dispatcher.register(
				ClientCommands.literal("slayer")
						.executes(ctx -> {
							pendingScreen = SlayerHomeScreen::new;
							return 1;
						})
						.then(ClientCommands.literal("settings").executes(ctx -> {
							pendingScreen = () -> new SlayerSettingsScreen(new SlayerHomeScreen());
							return 1;
						}))
						.then(ClientCommands.literal("gui").executes(ctx -> {
							pendingScreen = () -> new SlayerHudEditorScreen(null);
							return 1;
						}))
						.then(ClientCommands.literal("history").executes(ctx -> {
							pendingScreen = () -> new SlayerHistoryScreen(new SlayerHomeScreen());
							return 1;
						}))
						.then(ClientCommands.literal("kills").executes(ctx -> {
							pendingScreen = () -> new SlayerKillStatsScreen(new SlayerHomeScreen());
							return 1;
						}))
						.then(ClientCommands.literal("cocoons").executes(ctx -> {
							pendingScreen = () -> new SlayerCocoonScreen(new SlayerHomeScreen());
							return 1;
						}))
						.then(ClientCommands.literal("luck").executes(ctx -> {
							pendingScreen = () -> new SlayerLuckScreen(new SlayerHomeScreen());
							return 1;
						}))
						.then(ClientCommands.literal("carry").executes(ctx -> {
							pendingScreen = () -> new io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerCarryScreen(new SlayerHomeScreen());
							return 1;
						}))
						.then(ClientCommands.literal("boss").executes(ctx -> {
							pendingScreen = () -> new SlayerSettingsScreen(new SlayerHomeScreen(), "Boss-Hilfen");
							return 1;
						}))
						.then(ClientCommands.literal("sell").executes(ctx -> {
							pendingScreen = () -> new io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerSellScreen(new SlayerHomeScreen());
							return 1;
						}))
						.then(ClientCommands.literal("bank").executes(ctx -> {
							pendingScreen = () -> new io.github.virtualplaygroundv1.hypixelslayer.client.gui.SlayerBankScreen(new SlayerHomeScreen());
							return 1;
						}))
						.then(ClientCommands.literal("export").executes(ctx -> {
							io.github.virtualplaygroundv1.hypixelslayer.client.export.CsvExport.exportAll();
							return 1;
						}))
						.then(ClientCommands.literal("level").executes(ctx -> {
							pendingScreen = () -> new SlayerLevelScreen(new SlayerHomeScreen());
							return 1;
						}))
						.then(ClientCommands.literal("profit")
								.executes(ctx -> {
									pendingScreen = () -> new SlayerSettingsScreen(new SlayerHomeScreen(), "Profit");
									return 1;
								})
								.then(ClientCommands.literal("reset")
										.executes(ctx -> {
											SlayerProfitTracker.resetCommand();
											return 1;
										})
										.then(ClientCommands.literal("confirm").executes(ctx -> {
											SlayerProfitTracker.resetConfirmed();
											return 1;
										}))))
						.then(ClientCommands.literal("debug").executes(ctx -> {
							SlayerTracker.dumpSidebar();
							return 1;
						}))
						// Vorschau der Bildschirm-Meldungen, z. B. /slayer test cocoon
						.then(ClientCommands.literal("test")
								.then(ClientCommands.literal("spawnsoon").executes(ctx -> test(Lang.t("Boss spawnt gleich!", "Boss spawning soon!"), "Revenant Horror IV", AlertHud.COLOR_SPAWN_SOON)))
								.then(ClientCommands.literal("spawn").executes(ctx -> test(Lang.t("Boss gespawnt!", "Boss spawned!"), "Revenant Horror IV", AlertHud.COLOR_SPAWN)))
								.then(ClientCommands.literal("kill").executes(ctx -> test(Lang.t("Boss besiegt!", "Boss killed!"),
										"Revenant Horror IV  ·  " + Lang.t("12,4 s", "12.4 s"), AlertHud.COLOR_KILL)))
								.then(ClientCommands.literal("cocoon").executes(ctx -> test("Boss cocooned!", "Revenant Horror IV", AlertHud.COLOR_COCOON)))
								.then(ClientCommands.literal("mob").executes(ctx -> test("Mob cocooned!", "Crypt Ghoul", AlertHud.COLOR_COCOON)))
								.then(ClientCommands.literal("drop").executes(ctx -> {
									RareDropEffects.trigger("SCYTHE_BLADE", "Scythe Blade");
									return 1;
								}))
								.then(ClientCommands.literal("hud").executes(ctx -> {
									SlayerHud.startPreview();
									return 1;
								})))
		));

		// Chat-Nachrichten vom Server (Hypixel) auswerten
		ClientReceiveMessageEvents.GAME.register(SlayerTracker::onChat);
		ClientReceiveMessageEvents.GAME.register(io.github.virtualplaygroundv1.hypixelslayer.client.slayer.BuffTracker::onChat);
		ClientReceiveMessageEvents.GAME.register(SlayerProfitTracker::routeChat);

		// Profit-Tracker im Inventar: darüber zeichnen und bedienbar machen
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> ProfitTrackerScreenHook.attach(screen));

		// Slayer-HUD und Boss-Timer, darüber die Bildschirm-Meldungen
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("hypixelslayer", "slayer_hud"), SlayerHud::extract);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("hypixelslayer", "boss_center"),
				io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.BossHelper::extractCenter);
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("hypixelslayer", "alerts"), AlertHud::extract);

		// Boss-Hilfen: Hitbox, Beacon, Eier usw. in die Welt zeichnen
		net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents.END_EXTRACTION.register(
				io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.BossHelper::render);

		// Taste zum Öffnen des Menüs: ab Werk nicht belegt, frei wählbar unter Optionen → Steuerung (Kategorie "Hypixel Slayer")
		KeyMapping.Category keyCategory = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("hypixelslayer", "main"));
		KeyMapping openMenuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.hypixelslayer.open_menu",
				InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), keyCategory));

		// Geräusche stummgeschalteter Bosse und Mini-Bosse (Sounds → Boss-Geräusche)
		ClientTickEvents.END_CLIENT_TICK.register(client -> io.github.virtualplaygroundv1.hypixelslayer.client.slayer.MobSoundMuter.tick());

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (openMenuKey.consumeClick()) {
				if (client.gui.screen() == null) pendingScreen = SlayerHomeScreen::new;
			}
			if (pendingScreen != null) {
				Supplier<Screen> screen = pendingScreen;
				pendingScreen = null;
				client.gui.setScreen(screen.get());
			}
			SlayerTracker.tick(client);
			if (client.player != null && client.level != null) {
				SlayerQuestApi.tick();
				RngMeter.tick(client);
				SlayerLevels.tick(client);
				PurseApi.tick(client);
				ItemAddManager.tick(client);
				UsedItemTracker.tick(client);
				RareDropEffects.tick(client);
				io.github.virtualplaygroundv1.hypixelslayer.client.profit.SellAssistant.tick();
				io.github.virtualplaygroundv1.hypixelslayer.client.carry.CarryManager.tick(client);
			}
			io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.BossHelper.tick(client);
			io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.BossHelper.updateMarks(client);
			io.github.virtualplaygroundv1.hypixelslayer.client.slayer.TimeAnalysis.tick();
			io.github.virtualplaygroundv1.hypixelslayer.client.bosshelp.EntityMarker.tick();
			io.github.virtualplaygroundv1.hypixelslayer.client.slayer.BuffTracker.tick();
			io.github.virtualplaygroundv1.hypixelslayer.client.slayer.MayorInfo.tick();
			io.github.virtualplaygroundv1.hypixelslayer.client.slayer.SessionGoals.tick();
			SlayerProfitTracker.tick();
		});
	}

	private static int test(String title, String subtitle, int color) {
		AlertHud.show(title, subtitle, color);
		return 1;
	}

	public static String version() {
		return FabricLoader.getInstance().getModContainer("hypixelslayer")
				.map(c -> c.getMetadata().getVersion().getFriendlyString())
				.orElse("?");
	}
}
