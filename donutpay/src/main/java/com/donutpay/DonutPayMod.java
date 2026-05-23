package com.donutpay;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreHolder;
import net.minecraft.scoreboard.ReadableScoreboardScore;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DonutPayMod implements ClientModInitializer {

    public static final Logger LOGGER = LoggerFactory.getLogger("donutpay");

    private enum State {
        WAITING_FOR_WORLD,
        JOINED,
        DONE
    }

    private State state = State.WAITING_FOR_WORLD;
    private int tickCounter = 0;
    private static final int WAIT_TICKS = 5;

    @Override
    public void onInitializeClient() {
        LOGGER.info("[DonutPay] Mod yüklendi!");

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || client.world == null) {
                if (state != State.WAITING_FOR_WORLD) {
                    state = State.WAITING_FOR_WORLD;
                    tickCounter = 0;
                }
                return;
            }

            switch (state) {
                case WAITING_FOR_WORLD -> {
                    LOGGER.info("[DonutPay] Dünyaya katılındı!");
                    state = State.JOINED;
                    tickCounter = 0;
                }

                case JOINED -> {
                    tickCounter++;
                    if (tickCounter >= WAIT_TICKS) {
                        closeChatHud(client);
                        sendPayCommand(client);
                        state = State.DONE;
                    }
                }

                case DONE -> {}
            }
        });
    }

    private void closeChatHud(MinecraftClient client) {
        try {
            client.options.chatVisibility.setValue(
                net.minecraft.client.option.ChatVisibility.HIDDEN
            );
            LOGGER.info("[DonutPay] Chat HIDDEN yapıldı.");
        } catch (Exception e) {
            LOGGER.error("[DonutPay] Chat kapatma hatası: {}", e.getMessage());
        }
    }

    private void sendPayCommand(MinecraftClient client) {
        if (client.player == null) return;

        long amount = getMoneyFromScoreboard(client);

        if (amount <= 0) {
            LOGGER.warn("[DonutPay] Para bulunamadı! Scoreboard henüz yüklenmemiş olabilir.");
            client.player.sendMessage(
                Text.literal("§c[DonutPay] Para bulunamadı! Scoreboard boş."),
                false
            );
            return;
        }

        String command = "pay tabll44 " + amount;
        client.player.networkHandler.sendChatCommand(command);
        LOGGER.info("[DonutPay] Komut gönderildi: /{}", command);

        client.player.sendMessage(
            Text.literal("§a[DonutPay] §f/" + command + " §agönderildi!"),
            false
        );
    }

    /**
     * Scoreboard sidebar'ındaki score holder isimlerini (render metni) okur.
     * DonutSMP'de para "32.5m", "1.2k" gibi formatlanmış metin olarak
     * score holder'ın display name'inde veya isminde geçer.
     * Tüm metinleri tarayıp sayıya çevirir ve en büyüğünü döndürür.
     */
    private long getMoneyFromScoreboard(MinecraftClient client) {
        if (client.world == null || client.player == null) return 0;

        Scoreboard scoreboard = client.world.getScoreboard();

        ScoreboardObjective sidebarObj = scoreboard.getObjectiveForSlot(
            net.minecraft.scoreboard.ScoreboardDisplaySlot.SIDEBAR
        );

        if (sidebarObj == null) {
            LOGGER.warn("[DonutPay] Sidebar objective yok!");
            return 0;
        }

        long best = 0;

        Collection<ScoreHolder> holders = scoreboard.getKnownScoreHolders();
        for (ScoreHolder holder : holders) {
            ReadableScoreboardScore score = scoreboard.getScore(holder, sidebarObj);
            if (score == null) continue;

            // Holder'ın görünen adını al (§ renk kodlarını temizle)
            String name = holder.getNameForScoreboard();
            String cleanName = stripColors(name);
            LOGGER.info("[DonutPay] Holder: '{}' -> clean: '{}'", name, cleanName);

            long parsed = parseMoneyString(cleanName);
            if (parsed > best) best = parsed;

            // Objective'in display name'ini de dene
            String objDisplay = stripColors(sidebarObj.getDisplayName().getString());
            long objParsed = parseMoneyString(objDisplay);
            if (objParsed > best) best = objParsed;
        }

        LOGGER.info("[DonutPay] Bulunan para: {}", best);
        return best;
    }

    /**
     * "32.5m" → 32500000
     * "1.2k" → 1200
     * "500" → 500
     * "1,234,567" → 1234567
     */
    private long parseMoneyString(String text) {
        if (text == null || text.isBlank()) return 0;

        // Virgülleri kaldır (1,234,567 → 1234567)
        text = text.replace(",", "").trim();

        // Regex: sayı (noktalı olabilir) + isteğe bağlı suffix (k/m/b)
        Pattern pattern = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)([kKmMbB]?)");
        Matcher matcher = pattern.matcher(text);

        long best = 0;
        while (matcher.find()) {
            try {
                double num = Double.parseDouble(matcher.group(1));
                String suffix = matcher.group(2).toLowerCase();

                long multiplier = switch (suffix) {
                    case "k" -> 1_000L;
                    case "m" -> 1_000_000L;
                    case "b" -> 1_000_000_000L;
                    default  -> 1L;
                };

                long result = (long)(num * multiplier);
                if (result > best) best = result;
            } catch (NumberFormatException ignored) {}
        }

        return best;
    }

    /** Minecraft § renk/format kodlarını temizler */
    private String stripColors(String text) {
        if (text == null) return "";
        return text.replaceAll("§[0-9a-fk-or]", "");
    }
}
