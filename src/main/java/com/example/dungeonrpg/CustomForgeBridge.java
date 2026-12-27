package com.example.dungeonrpg;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.List;
import java.util.Map;

/**
 * CustomForge v1.2 PDC & Vault 경제 브리지.
 * - CustomForge 강화 단계(customforge:enhance_level) 직접 판독
 * - 던전 클리어 시 CustomForge와 100% 호환되는 각인 뽑기권 / 방지권 / 전설·신화 랜덤권 직접 지급!
 */
public final class CustomForgeBridge {

    private final NamespacedKey enhanceLevelKey = new NamespacedKey("customforge", "enhance_level");
    private final NamespacedKey gachaTicketKey = new NamespacedKey("customforge", "gacha_ticket");
    private final NamespacedKey protectTicketKey = new NamespacedKey("customforge", "protect_ticket");
    private final NamespacedKey legendaryTicketKey = new NamespacedKey("customforge", "legendary_random_ticket");
    private final NamespacedKey mythicTicketKey = new NamespacedKey("customforge", "mythic_random_ticket");

    private Economy economy;

    public void hookVault() {
        try {
            Class.forName("net.milkbowl.vault.economy.Economy", false, getClass().getClassLoader());
            RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
            if (rsp != null) economy = rsp.getProvider();
        } catch (Throwable ignored) {
            economy = null;
        }
    }

    public int getEnhanceLevel(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return 0;
        Integer lvl = item.getItemMeta().getPersistentDataContainer().get(enhanceLevelKey, PersistentDataType.INTEGER);
        return (lvl != null) ? Math.max(0, Math.min(10, lvl)) : 0;
    }

    public boolean withdrawGold(Player player, long amount) {
        if (amount <= 0) return true;
        if (economy == null) return true;
        if (economy.getBalance(player) < amount) return false;
        return economy.withdrawPlayer(player, amount).transactionSuccess();
    }

    public void depositGold(Player player, long amount) {
        if (amount <= 0 || economy == null) return;
        economy.depositPlayer(player, amount);
    }

    public void giveGachaTicket(Player player, int amount) {
        ItemStack stack = createTaggedTicket(Material.PAPER, amount, gachaTicketKey,
                Component.text("대장간 각인 뽑기권", NamedTextColor.GOLD, TextDecoration.BOLD),
                List.of(Component.text("대장장이 NPC 각인 뽑기 1회 무료 사용!", NamedTextColor.GRAY)));
        giveOrDrop(player, stack);
    }

    public void giveProtectTicket(Player player, int amount) {
        ItemStack stack = createTaggedTicket(Material.AMETHYST_SHARD, amount, protectTicketKey,
                Component.text("강화 하락 방지권", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD),
                List.of(Component.text("대장간 강화 실패 시 단계 하락을 막아줍니다.", NamedTextColor.GRAY)));
        giveOrDrop(player, stack);
    }

    public void giveLegendaryTicket(Player player, int amount) {
        ItemStack stack = createTaggedTicket(Material.NETHER_STAR, amount, legendaryTicketKey,
                Component.text("★ 전설 각인 랜덤권 ★", NamedTextColor.GOLD, TextDecoration.BOLD),
                List.of(Component.text("대장간 GUI에서 전설 각인 1종을 확정 획득합니다!", NamedTextColor.YELLOW)));
        giveOrDrop(player, stack);
    }

    public void giveMythicTicket(Player player, int amount) {
        ItemStack stack = createTaggedTicket(Material.ENCHANTED_GOLDEN_APPLE, amount, mythicTicketKey,
                Component.text("✦ 신화 각인 랜덤권 ✦", NamedTextColor.RED, TextDecoration.BOLD),
                List.of(Component.text("대장간 GUI에서 영구 신화 도감 1종 해금! (중복 시 신화 파편 +1)", NamedTextColor.GOLD)));
        giveOrDrop(player, stack);
    }

    private ItemStack createTaggedTicket(Material mat, int amount, NamespacedKey key, Component title, List<Component> lore) {
        ItemStack stack = new ItemStack(mat, Math.max(1, amount));
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(title.decoration(TextDecoration.ITALIC, false));
            meta.lore(lore.stream().map(c -> c.decoration(TextDecoration.ITALIC, false)).toList());
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void giveOrDrop(Player player, ItemStack stack) {
        Map<Integer, ItemStack> left = player.getInventory().addItem(stack);
        for (ItemStack d : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), d);
        }
    }
}
