package com.example.dungeonrpg;

import com.example.dungeonrpg.DungeonEnums.Difficulty;
import com.example.dungeonrpg.DungeonEnums.DungeonTier;
import com.example.dungeonrpg.DungeonEnums.MidBossBuff;
import com.example.dungeonrpg.DungeonEnums.RpgClass;
import com.example.dungeonrpg.DungeonEnums.StatType;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.profile.PlayerTextures;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 던전 통합 UI (커스텀 리소스팩 RPG 버튼 적용 · 다크 미니멀 레이아웃) + 던전 안내관 Mannequin NPC.
 */
public final class DungeonUiManager {

    public enum GuiKind { HUB, STATS, BUFF_PICK, COMPASS }

    public static final class DungeonGuiHolder implements InventoryHolder {
        public final GuiKind kind;
        private Inventory inv;

        public DungeonGuiHolder(GuiKind kind) {
            this.kind = kind;
        }

        public void setInventory(Inventory inv) { this.inv = inv; }
        @Override public Inventory getInventory() { return inv; }
    }

    private final DungeonRPGPlugin plugin;
    private final NamespacedKey npcTagKey;
    private final Map<UUID, Difficulty> selectedDifficulty = new HashMap<>();

    public DungeonUiManager(DungeonRPGPlugin plugin) {
        this.plugin = plugin;
        this.npcTagKey = new NamespacedKey(plugin, "dungeon_guide_npc");
    }

    public Difficulty getDifficulty(UUID pid) {
        return selectedDifficulty.getOrDefault(pid, Difficulty.NORMAL);
    }

    // =========================================================================
    // 던전 안내관 Mannequin NPC (customforge:entity/dungeon_guide_npc 스킨!)
    // =========================================================================
    public void spawnGuideNpc(Player player) {
        Location loc = player.getLocation();
        World w = loc.getWorld();
        if (w == null) return;
        w.spawn(loc, Mannequin.class, m -> {
            m.setImmovable(true);
            m.setInvulnerable(true);
            m.setSilent(true);
            m.setPersistent(true);
            m.setRemoveWhenFarAway(false);
            m.customName(plainBold(plugin.getConfig().getString("npc.display-name", "던전 안내관"), NamedTextColor.LIGHT_PURPLE));
            m.setCustomNameVisible(true);
            m.setDescription(plain(plugin.getConfig().getString("npc.subtitle", "우클릭으로 8대 보스 던전 · 파티 · 스탯"), NamedTextColor.AQUA));
            m.setProfile(ResolvableProfile.resolvableProfile()
                    .skinPatch(p -> p
                            .body(Key.key("customforge", "entity/dungeon_guide_npc"))
                            .model(PlayerTextures.SkinModel.CLASSIC))
                    .build());
            EntityEquipment eq = m.getEquipment();
            if (eq != null) {
                eq.setItemInMainHand(new ItemStack(Material.COMPASS));
                eq.setItemInOffHand(new ItemStack(Material.AMETHYST_CLUSTER));
            }
            m.getPersistentDataContainer().set(npcTagKey, PersistentDataType.BYTE, (byte) 1);
        });
        player.playSound(loc, Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.3f);
        player.sendMessage(Component.text("[던전 NPC] 마네킹 던전 안내관을 소환했습니다! (제거: 바라보고 /던전npc 제거)", NamedTextColor.GREEN));
    }

    public void removeLookedGuideNpc(Player player) {
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        Entity best = null;
        double bestScore = -1;
        for (Entity e : player.getNearbyEntities(6, 6, 6)) {
            if (!isGuideNpc(e)) continue;
            Vector to = e.getLocation().add(0, 1, 0).toVector().subtract(eye.toVector());
            double dot = to.normalize().dot(dir);
            if (dot > 0.78 && dot > bestScore) {
                bestScore = dot;
                best = e;
            }
        }
        if (best == null) {
            player.sendMessage(Component.text("[던전 NPC] 6칸 이내 바라보는 던전 안내관이 없습니다.", NamedTextColor.RED));
            return;
        }
        best.remove();
        player.sendMessage(Component.text("[던전 NPC] 던전 안내관을 제거했습니다.", NamedTextColor.YELLOW));
    }

    public boolean isGuideNpc(Entity e) {
        return e != null && e.getPersistentDataContainer().has(npcTagKey, PersistentDataType.BYTE);
    }

    // =========================================================================
    // 1. 메인 던전 허브 GUI (54칸 · 다크 미니멀 + 커스텀 버튼)
    // =========================================================================
    public void openHubGui(Player player) {
        DungeonGuiHolder holder = new DungeonGuiHolder(GuiKind.HUB);
        Inventory inv = Bukkit.createInventory(holder, 54, plainBold("8대 보스 던전 · 레이드 허브", NamedTextColor.LIGHT_PURPLE));
        holder.setInventory(inv);
        renderHubGui(inv, player);
        player.openInventory(inv);
    }

    public void renderHubGui(Inventory inv, Player player) {
        inv.clear();
        fillRow(inv, 0, Material.BLACK_STAINED_GLASS_PANE);
        fillRow(inv, 5, Material.BLACK_STAINED_GLASS_PANE);

        Difficulty diff = getDifficulty(player.getUniqueId());
        DungeonSessionManager.Party party = plugin.getSessionManager().getParty(player.getUniqueId());
        int partySize = (party != null) ? party.onlineMembers().size() : 1;

        // 상단 바: 난이도 전환(2) · 파티 현황(4) · 직업 미리보기(6)
        inv.setItem(2, icon(diff.icon, plainBold("난이도: " + diff.label, diff.color), List.of(
                plain("보스 체력 " + diff.hpMult + "x · 공격 " + diff.atkMult + "x", NamedTextColor.GRAY),
                plain("골드 보상 " + diff.goldMult + "x · 엘릭서 " + diff.elixirReward + "개 · 뽑기권 " + diff.gachaTickets + "장", NamedTextColor.GOLD),
                plain(diff.mythTicketChance > 0 ? "★ 신화/전설 각인 랜덤권 드롭!" : (diff.legTicketChance > 0 ? "★ 전설 각인 랜덤권 드롭!" : "클리어 골드 & 기본 성장 보상"), NamedTextColor.AQUA),
                plain("▶ 클릭하여 난이도 변경", NamedTextColor.YELLOW)
        )));

        List<Component> pLore = new ArrayList<>();
        pLore.add(plain("현재 인원: " + partySize + " / " + plugin.getMaxPartySize()
                + (plugin.isSoloMode() ? " (솔로 테스트 ON)" : " (최소 " + plugin.getMinPartySize() + "인)"), NamedTextColor.AQUA));
        if (party != null) {
            for (Player m : party.onlineMembers()) {
                pLore.add(plain(" • " + m.getName() + (party.leader.equals(m.getUniqueId()) ? " (파티장)" : ""), NamedTextColor.WHITE));
            }
        }
        pLore.add(plain("/파티 생성 · /파티 초대 <닉네임>", NamedTextColor.GRAY));
        inv.setItem(4, uiButton(Material.NETHER_STAR, "ui_dungeon", plainBold("파티 현황", NamedTextColor.LIGHT_PURPLE), pLore));

        ItemStack held = player.getInventory().getItemInMainHand();
        RpgClass cls = RpgClass.fromMaterial(held.getType());
        int enh = plugin.getForgeBridge().getEnhanceLevel(held);
        inv.setItem(6, icon(cls != null ? cls.icon : Material.BARRIER,
                plainBold("내 직업: " + (cls != null ? cls.label + " (+" + enh + ")" : "무기를 손에 드세요!"),
                        cls != null ? cls.color : NamedTextColor.RED),
                cls != null
                        ? List.of(
                                plain("2번(+5): " + cls.mobility.name(), NamedTextColor.GRAY),
                                plain("3번(+6): " + cls.skill1.name(), NamedTextColor.AQUA),
                                plain("4번(+7): " + cls.skill2.name(), NamedTextColor.LIGHT_PURPLE),
                                plain("5번(+8): " + cls.ultimate.name(), NamedTextColor.GOLD)
                        )
                        : List.of(plain("7도구(검·도끼·활·곡괭이·삽·괭이·낚싯대·창·철퇴)", NamedTextColor.GRAY))
        ));

        // 2행(10,12,14,16): T1~T4 던전 / 4행(28,30,32,34): T5~T8 고티어 초대형 보스 던전!
        int[] slots = {10, 12, 14, 16, 28, 30, 32, 34};
        DungeonTier[] tiers = DungeonTier.values();
        for (int i = 0; i < tiers.length; i++) {
            DungeonTier t = tiers[i];
            boolean unlocked = plugin.isSoloMode() || plugin.hasUnlockedDungeon(player.getUniqueId(), t);
            long cd = plugin.getCooldownRemainingSec(player.getUniqueId(), t);
            List<Component> lore = new ArrayList<>();
            lore.add(plain("보스: " + t.bossName, t.color));
            lore.add(plain("권장 강화: +" + t.recommendedEnhance + " · 높이 " + t.ceilingHeight + "칸", NamedTextColor.GRAY));
            if (t.isHighTier()) {
                lore.add(plainBold("★ 고티어 초대형 3D 보스 & 웅장 대성전 ★", NamedTextColor.GOLD));
            }
            lore.add(Component.empty());
            if (!unlocked) {
                lore.add(plainBold("🔒 미해금 (야생 거대 관문 탐색 필요)", NamedTextColor.RED));
                lore.add(plain("하단 [탐색 나침반] 구매 후 관문을 발견하세요!", NamedTextColor.GRAY));
            } else if (cd > 0 && !plugin.isSoloMode()) {
                lore.add(plain("⏳ 재입장 대기: " + (cd / 60) + "분 " + (cd % 60) + "초", NamedTextColor.YELLOW));
            } else {
                lore.add(plainBold("▶ 클릭하여 [" + diff.label + "] 난이도 입장!", NamedTextColor.GREEN));
            }
            ItemStack item = icon(unlocked ? t.icon : Material.IRON_BARS,
                    plainBold("T" + t.tier + " · " + t.dungeonName, unlocked ? t.color : NamedTextColor.DARK_GRAY), lore);
            if (unlocked && t.isHighTier()) applyGlint(item);
            inv.setItem(slots[i], item);
        }

        // 하단 컨트롤 바: 스탯 분배(46) · 탐색 나침반(48) · 엘릭서 제작(50) · 닫기(52)
        inv.setItem(46, icon(Material.EXPERIENCE_BOTTLE, plainBold("던전 스탯 분배 (무료 초기화)", NamedTextColor.AQUA), List.of(
                plain("남은 포인트: " + plugin.getAvailableStatPoints(player.getUniqueId()) + " pt", NamedTextColor.GOLD),
                plain("▶ 클릭하여 공격·민첩·체력·가속 분배", NamedTextColor.GREEN)
        )));
        inv.setItem(48, icon(Material.COMPASS, plainBold("야생 관문 탐색 나침반", NamedTextColor.YELLOW), List.of(
                plain("가격: " + String.format("%,d원", plugin.getCompassPrice()), NamedTextColor.GOLD),
                plain("미해금 던전의 야생 거대 관문 좌표를 추적합니다!", NamedTextColor.GRAY),
                plain("▶ 클릭하여 탐색 메뉴 열기", NamedTextColor.GREEN)
        )));
        inv.setItem(50, icon(Material.HONEY_BOTTLE, plainBold("즉시 회복 엘릭서 제작", NamedTextColor.RED), List.of(
                plain("비용: " + String.format("%,d원 + 황금 사과 1개", plugin.getElixirCraftCost()), NamedTextColor.GOLD),
                plain("던전 9번 슬롯에서 체력 55% 즉시 회복!", NamedTextColor.GREEN),
                plain("▶ 클릭하여 1개 제작", NamedTextColor.YELLOW)
        )));
        inv.setItem(52, uiButton(Material.BARRIER, "ui_close", plainBold("닫기", NamedTextColor.RED), List.of()));
    }

    // =========================================================================
    // 2. 던전 스탯 분배 GUI (27칸 · 무료 무제한 초기화)
    // =========================================================================
    public void openStatGui(Player player) {
        DungeonGuiHolder holder = new DungeonGuiHolder(GuiKind.STATS);
        Inventory inv = Bukkit.createInventory(holder, 27, plainBold("던전 전용 스탯 분배", NamedTextColor.AQUA));
        holder.setInventory(inv);
        renderStatGui(inv, player);
        player.openInventory(inv);
    }

    public void renderStatGui(Inventory inv, Player player) {
        inv.clear();
        fillRow(inv, 0, Material.BLACK_STAINED_GLASS_PANE);
        fillRow(inv, 2, Material.BLACK_STAINED_GLASS_PANE);

        int remain = plugin.getAvailableStatPoints(player.getUniqueId());
        int totalPts = plugin.getTotalEarnedStatPoints(player.getUniqueId());
        int lifeProg = plugin.getLifeExpProgress(player.getUniqueId());
        inv.setItem(4, icon(Material.NETHER_STAR, plainBold("남은 스탯 포인트: " + remain + " / " + totalPts + " pt", NamedTextColor.GOLD),
                List.of(
                        plain("다음 포인트까지 생활 숙련도: " + lifeProg + " / 100 EXP", NamedTextColor.AQUA),
                        plain("채광 · 농사 · 벌목 · 낚시 · 사냥으로 자동 획득! (최대 40pt)", NamedTextColor.GREEN),
                        plain("던전 내에서만 적용 · 언제든 무료 초기화!", NamedTextColor.GRAY)
                )));

        int[] statSlots = {10, 12, 14, 16};
        StatType[] types = StatType.values();
        for (int i = 0; i < types.length; i++) {
            StatType st = types[i];
            int cur = plugin.getPlayerStat(player.getUniqueId(), st);
            inv.setItem(statSlots[i], icon(st.icon, plainBold(st.label + " (현재 " + cur + " pt)", st.color), List.of(
                    plain(st.desc, NamedTextColor.WHITE),
                    Component.empty(),
                    plain("▶ 좌클릭: +1 투자 / Shift+좌클릭: +5 투자", NamedTextColor.GREEN)
            )));
        }

        inv.setItem(18, uiButton(Material.OAK_DOOR, "ui_back", plainBold("허브로 돌아가기", NamedTextColor.YELLOW), List.of()));
        inv.setItem(22, uiButton(Material.MILK_BUCKET, "ui_refresh", plainBold("스탯 무료 초기화", NamedTextColor.RED),
                List.of(plain("모든 포인트를 무료로 되돌립니다!", NamedTextColor.GRAY))));
        inv.setItem(26, uiButton(Material.BARRIER, "ui_close", plainBold("닫기", NamedTextColor.RED), List.of()));
    }

    // =========================================================================
    // 3. 중간보스 격파 3택1 버프 선택 GUI
    // =========================================================================
    public void openMidBuffGui(Player player) {
        DungeonGuiHolder holder = new DungeonGuiHolder(GuiKind.BUFF_PICK);
        Inventory inv = Bukkit.createInventory(holder, 27, plainBold("중간보스 격파 · 3택1 축복 선택", NamedTextColor.GOLD));
        holder.setInventory(inv);
        fillRow(inv, 0, Material.BLACK_STAINED_GLASS_PANE);
        fillRow(inv, 2, Material.BLACK_STAINED_GLASS_PANE);
        int[] slots = {11, 13, 15};
        List<MidBossBuff> buffs = MidBossBuff.all();
        for (int i = 0; i < buffs.size(); i++) {
            MidBossBuff b = buffs.get(i);
            ItemStack item = icon(b.icon, plainBold("✦ " + b.label, b.color), List.of(
                    plain(b.desc, NamedTextColor.WHITE),
                    Component.empty(),
                    plain("▶ 클릭하여 축복 선택", NamedTextColor.GREEN)
            ));
            applyGlint(item);
            inv.setItem(slots[i], item);
        }
        player.openInventory(inv);
    }

    // =========================================================================
    // 4. 야생 관문 탐색 나침반 구매 GUI
    // =========================================================================
    public void openCompassGui(Player player) {
        DungeonGuiHolder holder = new DungeonGuiHolder(GuiKind.COMPASS);
        Inventory inv = Bukkit.createInventory(holder, 27, plainBold("야생 거대 관문 탐색 나침반", NamedTextColor.YELLOW));
        holder.setInventory(inv);
        fillRow(inv, 0, Material.BLACK_STAINED_GLASS_PANE);
        fillRow(inv, 2, Material.BLACK_STAINED_GLASS_PANE);

        DungeonTier[] tiers = DungeonTier.values();
        for (int i = 0; i < tiers.length; i++) {
            DungeonTier t = tiers[i];
            boolean unlocked = plugin.hasUnlockedDungeon(player.getUniqueId(), t);
            inv.setItem(9 + i, icon(unlocked ? Material.LIME_DYE : Material.COMPASS,
                    plainBold("T" + t.tier + " " + t.dungeonName, unlocked ? NamedTextColor.GREEN : t.color),
                    unlocked
                            ? List.of(plain("✔ 이미 해금 완료 (NPC 즉시 입장 가능)", NamedTextColor.GREEN))
                            : List.of(
                                    plain("비용: " + String.format("%,d원", plugin.getCompassPrice()), NamedTextColor.GOLD),
                                    plain("클릭 시 야생에 거대 관문 생성 + 좌표 나침반 지급!", NamedTextColor.YELLOW)
                            )));
        }
        inv.setItem(18, uiButton(Material.OAK_DOOR, "ui_back", plainBold("허브로 돌아가기", NamedTextColor.YELLOW), List.of()));
        inv.setItem(26, uiButton(Material.BARRIER, "ui_close", plainBold("닫기", NamedTextColor.RED), List.of()));
        player.openInventory(inv);
    }

    // =========================================================================
    // GUI 클릭 핸들러
    // =========================================================================
    public void handleClick(Player player, DungeonGuiHolder holder, int slot, boolean shift) {
        switch (holder.kind) {
            case HUB -> {
                if (slot == 2) {
                    selectedDifficulty.put(player.getUniqueId(), getDifficulty(player.getUniqueId()).next());
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
                    renderHubGui(holder.getInventory(), player);
                    return;
                }
                if (slot == 46) { openStatGui(player); return; }
                if (slot == 48) { openCompassGui(player); return; }
                if (slot == 50) {
                    craftElixir(player);
                    return;
                }
                if (slot == 52) { player.closeInventory(); return; }
                int[] slots = {10, 12, 14, 16, 28, 30, 32, 34};
                DungeonTier[] tiers = DungeonTier.values();
                for (int i = 0; i < slots.length; i++) {
                    if (slots[i] == slot) {
                        player.closeInventory();
                        plugin.getSessionManager().startDungeon(player, tiers[i], getDifficulty(player.getUniqueId()));
                        return;
                    }
                }
            }
            case STATS -> {
                if (slot == 18) { openHubGui(player); return; }
                if (slot == 26) { player.closeInventory(); return; }
                if (slot == 22) {
                    plugin.resetPlayerStats(player.getUniqueId());
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f);
                    player.sendMessage(Component.text("[스탯] 모든 던전 스탯 포인트를 무료로 초기화했습니다!", NamedTextColor.GREEN));
                    renderStatGui(holder.getInventory(), player);
                    return;
                }
                int[] statSlots = {10, 12, 14, 16};
                StatType[] types = StatType.values();
                for (int i = 0; i < statSlots.length; i++) {
                    if (statSlots[i] == slot) {
                        int amt = shift ? 5 : 1;
                        if (plugin.investStat(player.getUniqueId(), types[i], amt)) {
                            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.4f);
                            renderStatGui(holder.getInventory(), player);
                        } else {
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 1.0f);
                        }
                        return;
                    }
                }
            }
            case BUFF_PICK -> {
                int[] slots = {11, 13, 15};
                List<MidBossBuff> buffs = MidBossBuff.all();
                for (int i = 0; i < slots.length; i++) {
                    if (slots[i] == slot) {
                        plugin.getSessionManager().selectMidBuff(player, buffs.get(i));
                        return;
                    }
                }
            }
            case COMPASS -> {
                if (slot == 18) { openHubGui(player); return; }
                if (slot == 26) { player.closeInventory(); return; }
                if (slot >= 9 && slot < 17) {
                    DungeonTier tier = DungeonTier.values()[slot - 9];
                    plugin.purchaseDiscoveryCompass(player, tier);
                    player.closeInventory();
                }
            }
        }
    }

    private void craftElixir(Player player) {
        long cost = plugin.getElixirCraftCost();
        if (!player.getInventory().contains(Material.GOLDEN_APPLE, 1)) {
            player.sendMessage(Component.text("[엘릭서] 황금 사과 1개가 필요합니다!", NamedTextColor.RED));
            return;
        }
        if (!plugin.getForgeBridge().withdrawGold(player, cost)) {
            player.sendMessage(Component.text("[엘릭서] 골드가 부족합니다! (" + String.format("%,d원", cost) + " 필요)", NamedTextColor.RED));
            return;
        }
        player.getInventory().removeItem(new ItemStack(Material.GOLDEN_APPLE, 1));
        Map<Integer, ItemStack> left = player.getInventory().addItem(plugin.getSkillEngine().createElixir(1));
        for (ItemStack d : left.values()) player.getWorld().dropItemNaturally(player.getLocation(), d);
        player.playSound(player.getLocation(), Sound.BLOCK_BREWING_STAND_BREW, 0.9f, 1.3f);
        player.sendMessage(Component.text("[엘릭서] 즉시 회복 엘릭서 1개를 제작했습니다!", NamedTextColor.GREEN));
    }

    private ItemStack uiButton(Material fallback, String modelId, Component name, List<Component> lore) {
        ItemStack s = icon(fallback, name, lore);
        ItemMeta m = s.getItemMeta();
        if (m != null) {
            m.setItemModel(new NamespacedKey("customforge", modelId));
            s.setItemMeta(m);
        }
        return s;
    }

    private ItemStack icon(Material mat, Component name, List<Component> lore) {
        ItemStack s = new ItemStack(mat);
        ItemMeta m = s.getItemMeta();
        if (m != null) {
            m.displayName(name);
            if (!lore.isEmpty()) m.lore(lore);
            s.setItemMeta(m);
        }
        return s;
    }

    private void applyGlint(ItemStack s) {
        ItemMeta m = s.getItemMeta();
        if (m != null) {
            m.setEnchantmentGlintOverride(true);
            s.setItemMeta(m);
        }
    }

    private void fillRow(Inventory inv, int row, Material mat) {
        ItemStack pane = icon(mat, Component.text(" "), List.of());
        for (int c = 0; c < 9; c++) inv.setItem(row * 9 + c, pane);
    }

    private Component plain(String s, NamedTextColor c) {
        return Component.text(s, c).decoration(TextDecoration.ITALIC, false);
    }

    private Component plainBold(String s, NamedTextColor c) {
        return Component.text(s, c, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false);
    }
}
