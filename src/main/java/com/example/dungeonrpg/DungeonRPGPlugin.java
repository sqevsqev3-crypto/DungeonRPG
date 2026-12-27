package com.example.dungeonrpg;

import com.example.dungeonrpg.DungeonEnums.DungeonTier;
import com.example.dungeonrpg.DungeonEnums.MidBossBuff;
import com.example.dungeonrpg.DungeonEnums.StatType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.block.data.Ageable;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CompassMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * DungeonRPG v1.0.0 — Paper 26.3 최대 4인 파티 보스 레이드 & 7도구 7직업 자동 스킬 RPG 플러그인.
 */
public final class DungeonRPGPlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {

    private static final int BASE_STAT_POINTS = 5;
    private static final int MAX_STAT_POINTS = 40;
    private static final int LIFE_EXP_PER_POINT = 100;

    private DungeonWorldBuilder worldBuilder;
    private BossRigEngine bossRigEngine;
    private ClassSkillEngine skillEngine;
    private DungeonSessionManager sessionManager;
    private DungeonUiManager uiManager;
    private CustomForgeBridge forgeBridge;
    private BetterModelBridge betterModelBridge;
    private SchematicArenaBridge schematicBridge;

    private String dungeonWorldName = "dungeon_world";
    private int minPartySize = 2;
    private int maxPartySize = 4;
    private boolean soloMode = false;
    private long clearCooldownSeconds = 3600L;
    private long elixirCraftCost = 800L;
    private int elixirCooldownSec = 18;
    private double elixirHealRatio = 0.55;
    private long compassPrice = 1500L;
    private double discoverRadius = 18.0;
    private int minGateDist = 350;
    private int maxGateDist = 1400;

    private double adminHpMult = 1.0;
    private double adminAtkMult = 1.0;

    // 영구 데이터 (해금 던전 · 1시간 쿨타임 · 던전 스탯 · 야생 거대 관문 좌표)
    private File dataFile;
    private YamlConfiguration dataConfig;
    private boolean dataDirty = false;
    private final Map<UUID, Set<String>> unlockedDungeons = new HashMap<>();
    private final Map<UUID, Map<String, Long>> cooldownMap = new HashMap<>();
    private final Map<UUID, EnumMap<StatType, Integer>> playerStats = new HashMap<>();
    private final Map<UUID, Integer> playerLifeExp = new HashMap<>();
    private final Map<DungeonTier, Location> overworldGateways = new EnumMap<>(DungeonTier.class);

    private BukkitTask rigTask;
    private BukkitTask ambientTask;
    private BukkitTask gatewayScanTask;
    private BukkitTask saveTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadSettings();

        forgeBridge = new CustomForgeBridge();
        forgeBridge.hookVault();
        betterModelBridge = new BetterModelBridge(this);
        betterModelBridge.detectEngine();
        schematicBridge = new SchematicArenaBridge(this);
        schematicBridge.init();
        worldBuilder = new DungeonWorldBuilder(this);
        bossRigEngine = new BossRigEngine(this);
        skillEngine = new ClassSkillEngine(this);
        sessionManager = new DungeonSessionManager(this);
        uiManager = new DungeonUiManager(this);

        loadDataFile();

        getServer().getPluginManager().registerEvents(this, this);
        bindCommand("dungeon");
        bindCommand("party");
        bindCommand("dungeonnpc");
        bindCommand("dungeonadmin");

        // 2틱(0.1초)마다 3D 보스 리그 애니메이션 + 레이드 기믹 실행
        rigTask = Bukkit.getScheduler().runTaskTimer(this, () ->
                bossRigEngine.tickAllBosses(sessionManager.collectBossParties()), 2L, 2L);

        // 10틱(0.5초)마다 던전 테마 분위기 파티클 & 봉인석 연출
        ambientTask = Bukkit.getScheduler().runTaskTimer(this, () ->
                sessionManager.tickAmbientEffects(), 10L, 10L);

        // 2초마다 야생 거대 관문 발견 proximity 체크
        gatewayScanTask = Bukkit.getScheduler().runTaskTimer(this, this::scanGatewayDiscoveries, 40L, 40L);

        // 3분마다 자동 저장
        saveTask = Bukkit.getScheduler().runTaskTimer(this, this::saveIfDirty, 3600L, 3600L);

        // 서버 재시작 후 dungeon_world에 남아 있는 고아 보스/디스플레이 완전 정리!
        World existingDw = Bukkit.getWorld(dungeonWorldName);
        if (existingDw != null) {
            sessionManager.purgeOrphanedEntities(existingDw);
        }

        getLogger().info("DungeonRPG v1.0.0 활성화 완료! (8대 보스 던전 · 7직업 자동 스킬 · 최대 4인 파티)");
    }

    @Override
    public void onDisable() {
        if (rigTask != null) rigTask.cancel();
        if (ambientTask != null) ambientTask.cancel();
        if (gatewayScanTask != null) gatewayScanTask.cancel();
        if (saveTask != null) saveTask.cancel();
        if (sessionManager != null) sessionManager.cleanupAll();
        if (bossRigEngine != null) bossRigEngine.cleanupAll();
        if (betterModelBridge != null) betterModelBridge.cleanupAll();
        saveDataNow();
    }

    private void bindCommand(String name) {
        var cmd = getCommand(name);
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
    }

    private void loadSettings() {
        dungeonWorldName = getConfig().getString("dungeon-world", "dungeon_world");
        minPartySize = Math.max(1, getConfig().getInt("party.min-players", 2));
        maxPartySize = Math.max(minPartySize, getConfig().getInt("party.max-players", 4));
        soloMode = getConfig().getBoolean("party.solo-mode-default", false);
        clearCooldownSeconds = Math.max(60L, getConfig().getLong("cooldown.clear-cooldown-seconds", 3600L));
        elixirCraftCost = Math.max(0L, getConfig().getLong("elixir.craft-cost-gold", 800L));
        elixirCooldownSec = Math.max(5, getConfig().getInt("elixir.cooldown-seconds", 18));
        elixirHealRatio = Math.max(0.1, Math.min(1.0, getConfig().getDouble("elixir.heal-ratio", 0.55)));
        compassPrice = Math.max(0L, getConfig().getLong("compass.price-gold", 1500L));
        discoverRadius = Math.max(6.0, getConfig().getDouble("compass.discover-radius", 18.0));
        minGateDist = Math.max(100, getConfig().getInt("compass.min-distance-from-spawn", 350));
        maxGateDist = Math.max(minGateDist + 100, getConfig().getInt("compass.max-distance-from-spawn", 1400));
    }

    // =========================================================================
    // 데이터 영구 저장 / 로드
    // =========================================================================
    private void loadDataFile() {
        dataFile = new File(getDataFolder(), "data.yml");
        if (!dataFile.exists()) {
            try {
                if (dataFile.getParentFile() != null) dataFile.getParentFile().mkdirs();
                dataFile.createNewFile();
            } catch (IOException ignored) {}
        }
        dataConfig = YamlConfiguration.loadConfiguration(dataFile);

        ConfigurationSection uSec = dataConfig.getConfigurationSection("unlocked");
        if (uSec != null) {
            for (String k : uSec.getKeys(false)) {
                try {
                    unlockedDungeons.put(UUID.fromString(k), new HashSet<>(uSec.getStringList(k)));
                } catch (IllegalArgumentException ignored) {}
            }
        }
        ConfigurationSection cSec = dataConfig.getConfigurationSection("cooldowns");
        if (cSec != null) {
            for (String k : cSec.getKeys(false)) {
                try {
                    UUID pid = UUID.fromString(k);
                    ConfigurationSection sub = cSec.getConfigurationSection(k);
                    if (sub == null) continue;
                    Map<String, Long> m = new HashMap<>();
                    for (String tid : sub.getKeys(false)) m.put(tid, sub.getLong(tid, 0L));
                    cooldownMap.put(pid, m);
                } catch (IllegalArgumentException ignored) {}
            }
        }
        ConfigurationSection sSec = dataConfig.getConfigurationSection("stats");
        if (sSec != null) {
            for (String k : sSec.getKeys(false)) {
                try {
                    UUID pid = UUID.fromString(k);
                    ConfigurationSection sub = sSec.getConfigurationSection(k);
                    if (sub == null) continue;
                    EnumMap<StatType, Integer> em = new EnumMap<>(StatType.class);
                    for (StatType st : StatType.values()) em.put(st, Math.max(0, sub.getInt(st.name(), 0)));
                    playerStats.put(pid, em);
                } catch (IllegalArgumentException ignored) {}
            }
        }
        ConfigurationSection lSec = dataConfig.getConfigurationSection("life-exp");
        if (lSec != null) {
            for (String k : lSec.getKeys(false)) {
                try {
                    playerLifeExp.put(UUID.fromString(k), Math.max(0, lSec.getInt(k, 0)));
                } catch (IllegalArgumentException ignored) {}
            }
        }
        ConfigurationSection gSec = dataConfig.getConfigurationSection("gateways");
        if (gSec != null) {
            for (String k : gSec.getKeys(false)) {
                DungeonTier t = DungeonTier.fromId(k);
                if (t == null) continue;
                World w = Bukkit.getWorld(gSec.getString(k + ".world", "world"));
                if (w != null) {
                    overworldGateways.put(t, new Location(w,
                            gSec.getDouble(k + ".x"), gSec.getDouble(k + ".y"), gSec.getDouble(k + ".z")));
                }
            }
        }
    }

    private void saveIfDirty() {
        if (dataDirty) saveDataNow();
    }

    private void saveDataNow() {
        if (dataConfig == null || dataFile == null) return;
        dataConfig.set("unlocked", null);
        for (var e : unlockedDungeons.entrySet()) {
            dataConfig.set("unlocked." + e.getKey(), new ArrayList<>(e.getValue()));
        }
        dataConfig.set("cooldowns", null);
        for (var e : cooldownMap.entrySet()) {
            for (var ce : e.getValue().entrySet()) {
                dataConfig.set("cooldowns." + e.getKey() + "." + ce.getKey(), ce.getValue());
            }
        }
        dataConfig.set("stats", null);
        for (var e : playerStats.entrySet()) {
            for (var se : e.getValue().entrySet()) {
                dataConfig.set("stats." + e.getKey() + "." + se.getKey().name(), se.getValue());
            }
        }
        dataConfig.set("life-exp", null);
        for (var e : playerLifeExp.entrySet()) {
            dataConfig.set("life-exp." + e.getKey(), e.getValue());
        }
        dataConfig.set("gateways", null);
        for (var e : overworldGateways.entrySet()) {
            Location l = e.getValue();
            if (l.getWorld() == null) continue;
            String p = "gateways." + e.getKey().id;
            dataConfig.set(p + ".world", l.getWorld().getName());
            dataConfig.set(p + ".x", l.getX());
            dataConfig.set(p + ".y", l.getY());
            dataConfig.set(p + ".z", l.getZ());
        }
        try {
            dataConfig.save(dataFile);
            dataDirty = false;
        } catch (IOException ignored) {}
    }

    // =========================================================================
    // 해금 · 쿨타임 · 스탯 · 야생 거대 관문 탐색
    // =========================================================================
    public boolean hasUnlockedDungeon(UUID pid, DungeonTier tier) {
        return unlockedDungeons.getOrDefault(pid, Set.of()).contains(tier.id);
    }

    public void unlockDungeon(UUID pid, DungeonTier tier) {
        unlockedDungeons.computeIfAbsent(pid, k -> new HashSet<>()).add(tier.id);
        dataDirty = true;
    }

    public long getCooldownRemainingSec(UUID pid, DungeonTier tier) {
        long end = cooldownMap.getOrDefault(pid, Map.of()).getOrDefault(tier.id, 0L);
        long diff = end - System.currentTimeMillis();
        return diff > 0L ? (diff / 1000L) : 0L;
    }

    public void setClearCooldown(UUID pid, DungeonTier tier) {
        cooldownMap.computeIfAbsent(pid, k -> new HashMap<>())
                .put(tier.id, System.currentTimeMillis() + clearCooldownSeconds * 1000L);
        dataDirty = true;
    }

    public int getPlayerStat(UUID pid, StatType type) {
        return playerStats.getOrDefault(pid, new EnumMap<>(StatType.class)).getOrDefault(type, 0);
    }

    public int getLifeExp(UUID pid) {
        return playerLifeExp.getOrDefault(pid, 0);
    }

    public int getTotalEarnedStatPoints(UUID pid) {
        int earned = BASE_STAT_POINTS + (getLifeExp(pid) / LIFE_EXP_PER_POINT);
        return Math.min(MAX_STAT_POINTS, earned);
    }

    public int getLifeExpProgress(UUID pid) {
        return getLifeExp(pid) % LIFE_EXP_PER_POINT;
    }

    public void addLifeExp(Player player, int amount) {
        if (player == null || amount <= 0) return;
        UUID pid = player.getUniqueId();
        int beforePts = getTotalEarnedStatPoints(pid);
        int nextExp = getLifeExp(pid) + amount;
        playerLifeExp.put(pid, nextExp);
        dataDirty = true;
        int afterPts = getTotalEarnedStatPoints(pid);
        if (afterPts > beforePts) {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
            player.sendActionBar(Component.text("✦ [생활 숙련도 상승!] 던전 스탯 포인트 +1 획득! (총 " + afterPts + "pt)",
                    NamedTextColor.GOLD, TextDecoration.BOLD));
        }
    }

    public int getAvailableStatPoints(UUID pid) {
        int used = 0;
        for (StatType st : StatType.values()) used += getPlayerStat(pid, st);
        return Math.max(0, getTotalEarnedStatPoints(pid) - used);
    }

    public boolean investStat(UUID pid, StatType type, int amount) {
        int avail = getAvailableStatPoints(pid);
        int add = Math.min(avail, Math.max(1, amount));
        if (add <= 0) return false;
        EnumMap<StatType, Integer> map = playerStats.computeIfAbsent(pid, k -> new EnumMap<>(StatType.class));
        map.put(type, map.getOrDefault(type, 0) + add);
        dataDirty = true;
        return true;
    }

    public void resetPlayerStats(UUID pid) {
        playerStats.remove(pid);
        dataDirty = true;
    }

    public void purchaseDiscoveryCompass(Player player, DungeonTier tier) {
        if (hasUnlockedDungeon(player.getUniqueId(), tier)) {
            player.sendMessage(Component.text("[던전] 이미 해금된 던전입니다! NPC에서 바로 입장할 수 있습니다.", NamedTextColor.GREEN));
            return;
        }
        if (!forgeBridge.withdrawGold(player, compassPrice)) {
            player.sendMessage(Component.text("[던전] 골드가 부족합니다! (" + String.format("%,d원", compassPrice) + " 필요)", NamedTextColor.RED));
            return;
        }
        Location gate = overworldGateways.computeIfAbsent(tier, t -> generateOverworldGateway(player.getWorld(), t));
        dataDirty = true;

        ItemStack compass = new ItemStack(Material.COMPASS);
        if (compass.getItemMeta() instanceof CompassMeta meta) {
            meta.displayName(Component.text("🧭 탐색 나침반 · " + tier.dungeonName, tier.color, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("야생 거대 관문 좌표: X=" + gate.getBlockX() + ", Z=" + gate.getBlockZ(), NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false),
                    Component.text("관문 근처(" + (int) discoverRadius + "칸 이내)에 도달하면 영구 해금됩니다!", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
            ));
            meta.setLodestone(gate);
            meta.setLodestoneTracked(false);
            compass.setItemMeta(meta);
        }
        Map<Integer, ItemStack> left = player.getInventory().addItem(compass);
        for (ItemStack d : left.values()) player.getWorld().dropItemNaturally(player.getLocation(), d);

        player.playSound(player.getLocation(), Sound.ITEM_LODESTONE_COMPASS_LOCK, 1.0f, 1.2f);
        player.sendMessage(Component.text("[관문 탐색] ", NamedTextColor.GOLD, TextDecoration.BOLD)
                .append(Component.text(tier.dungeonName + " 야생 거대 관문이 X=" + gate.getBlockX()
                        + ", Z=" + gate.getBlockZ() + " 에 위치합니다! 나침반을 따라 이동해 해금하세요!", NamedTextColor.WHITE)));
    }

    private Location generateOverworldGateway(World fallback, DungeonTier tier) {
        World overworld = Bukkit.getWorlds().stream()
                .filter(w -> w.getEnvironment() == World.Environment.NORMAL && !w.getName().equalsIgnoreCase(dungeonWorldName))
                .findFirst().orElse(fallback);
        Location spawn = overworld.getSpawnLocation();
        double angle = (tier.tier - 1) * (Math.PI / 4.0) + ThreadLocalRandom.current().nextDouble(-0.2, 0.2);
        double dist = minGateDist + (tier.tier * ((maxGateDist - minGateDist) / 9.0));
        int gx = spawn.getBlockX() + (int) Math.round(Math.cos(angle) * dist);
        int gz = spawn.getBlockZ() + (int) Math.round(Math.sin(angle) * dist);
        int gy = overworld.getHighestBlockYAt(gx, gz) + 1;
        Location gate = new Location(overworld, gx + 0.5, gy, gz + 0.5);
        worldBuilder.buildOverworldGateway(gate, tier);
        return gate;
    }

    private void scanGatewayDiscoveries() {
        if (overworldGateways.isEmpty()) return;
        double r2 = discoverRadius * discoverRadius;
        for (Player p : Bukkit.getOnlinePlayers()) {
            for (var e : overworldGateways.entrySet()) {
                DungeonTier tier = e.getKey();
                if (hasUnlockedDungeon(p.getUniqueId(), tier)) continue;
                Location gate = e.getValue();
                if (gate.getWorld() != null && gate.getWorld().equals(p.getWorld())
                        && p.getLocation().distanceSquared(gate) <= r2) {
                    unlockDungeon(p.getUniqueId(), tier);
                    p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.15f);
                    p.sendMessage(Component.text("★ [거대 관문 발견!] ", NamedTextColor.GOLD, TextDecoration.BOLD)
                            .append(Component.text("[" + tier.dungeonName + "] 던전이 영구 해금되었습니다! 이제 마을 던전 안내관 NPC에서 즉시 입장할 수 있습니다!", NamedTextColor.GREEN)));
                }
            }
        }
    }

    // =========================================================================
    // 이벤트 리스너 (자동 스킬 슬롯 · 엘릭서 · 봉인석 · 보스전 · NPC)
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGH)
    public void onHotbarSwitch(PlayerItemHeldEvent event) {
        Player p = event.getPlayer();
        DungeonSessionManager.DungeonInstance inst = sessionManager.getInstance(p.getUniqueId());
        if (inst == null) return;
        int next = event.getNewSlot();
        if (next >= 1 && next <= 4) {
            event.setCancelled(true);
            skillEngine.triggerSkillSlot(p, next, inst);
            Bukkit.getScheduler().runTask(this, () -> p.getInventory().setHeldItemSlot(0));
        } else if (next == 8) {
            event.setCancelled(true);
            skillEngine.tryUseElixir(p, inst);
            Bukkit.getScheduler().runTask(this, () -> p.getInventory().setHeldItemSlot(0));
        }
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        Player p = event.getPlayer();
        if (!sessionManager.isInDungeon(p)) return;
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            sessionManager.handleSealInteractOrBreak(p, event.getClickedBlock().getLocation());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player p = event.getPlayer();
        if (p.getWorld().getName().equalsIgnoreCase(dungeonWorldName)) {
            sessionManager.handleSealInteractOrBreak(p, event.getBlock().getLocation());
            event.setCancelled(true);
            return;
        }
        // 야생 생활 활동 → 던전 스탯 포인트 자동 누적! (채광 · 농사 · 벌목)
        Material m = event.getBlock().getType();
        String n = m.name();
        if (n.endsWith("_ORE") || m == Material.ANCIENT_DEBRIS) {
            addLifeExp(p, 3);
        } else if (m == Material.STONE || m == Material.DEEPSLATE || m == Material.NETHERRACK) {
            addLifeExp(p, 1);
        } else if (n.endsWith("_LOG") || n.endsWith("_WOOD")) {
            addLifeExp(p, 2);
        } else if (event.getBlock().getBlockData() instanceof Ageable age && age.getAge() >= age.getMaximumAge()) {
            addLifeExp(p, 3);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerFish(PlayerFishEvent event) {
        if (event.getState() == PlayerFishEvent.State.CAUGHT_FISH
                && !event.getPlayer().getWorld().getName().equalsIgnoreCase(dungeonWorldName)) {
            addLifeExp(event.getPlayer(), 6);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (event.getPlayer().getWorld().getName().equalsIgnoreCase(dungeonWorldName)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDropItem(PlayerDropItemEvent event) {
        if (sessionManager.isInDungeon(event.getPlayer())
                || skillEngine.isSkillHotbarIcon(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        // NPC 보호
        if (uiManager.isGuideNpc(event.getEntity())) {
            event.setCancelled(true);
            return;
        }
        // 보스 마네킹 외형(퍼펫)에 화살/근접이 닿으면 실제 보스 본체로 100% 피해 전달! (활 안 맞는 버그 원천 해결!)
        if (bossRigEngine.isBossPuppet(event.getEntity())) {
            event.setCancelled(true);
            BossRigEngine.ActiveBoss mapped = bossRigEngine.findBossByPuppet(event.getEntity());
            Player shooter = null;
            if (event.getDamager() instanceof Player p) shooter = p;
            else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
                shooter = p;
                proj.remove();
            }
            if (mapped != null && shooter != null && mapped.entity.isValid() && !mapped.entity.isDead()) {
                mapped.entity.damage(event.getDamage(), shooter);
            }
            return;
        }
        // T4 빙결 아군 타격 구출!
        if (event.getDamager() instanceof Player rescuer && event.getEntity() instanceof Player victim) {
            if (sessionManager.isInDungeon(rescuer)) {
                event.setCancelled(true);
                bossRigEngine.tryRescueFrozenAlly(rescuer, victim);
                return;
            }
        }
        // 플레이어 평타 및 원거리 투사체(활/쇠뇌/삼지창) 피해 기록 + 무력화 + 데미지 팝업!
        Player attacker = null;
        boolean isProjectileHit = false;
        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
            isProjectileHit = true;
        }
        if (attacker != null && event.getEntity() instanceof LivingEntity victim) {
            if (skillEngine.isApplyingSkillDamage(attacker.getUniqueId())) return;
            DungeonSessionManager.DungeonInstance inst = sessionManager.getInstance(attacker.getUniqueId());
            if (inst != null) {
                DungeonSessionManager.ParticipantState ps = inst.participants.get(attacker.getUniqueId());
                double dmg = event.getDamage();
                if (ps != null) {
                    int str = getPlayerStat(attacker.getUniqueId(), StatType.STR);
                    dmg *= (1.0 + str * 0.03);
                    if (ps.midBuff == MidBossBuff.ONSLAUGHT) dmg *= 1.22;
                    if (!isProjectileHit) {
                        dmg = skillEngine.handleJuicyBasicHit(attacker, victim, dmg, ps.rpgClass, inst);
                    } else {
                        skillEngine.showPopup(victim.getLocation().add(0, 1.5, 0), dmg, dmg >= 28.0);
                    }
                    BossRigEngine.ActiveBoss ab = bossRigEngine.getBoss(victim.getUniqueId());
                    if (ab != null) {
                        if (bossRigEngine.isGroggy(ab)) dmg *= 1.25;
                        bossRigEngine.applyStaggerAndCounter(ab, attacker,
                                ps.rpgClass.passive.staggerPower() * ps.rpgClass.staggerMult, false, inst.onlineParty());
                    }
                }
                event.setDamage(dmg);
                inst.recordDamage(attacker.getUniqueId(), dmg);
            }
        }
        // 플레이어 피격 시 철벽 버프 경감 + 파쇄자 패시브 경감
        if (event.getEntity() instanceof Player defender) {
            DungeonSessionManager.DungeonInstance inst = sessionManager.getInstance(defender.getUniqueId());
            if (inst != null) {
                DungeonSessionManager.ParticipantState ps = inst.participants.get(defender.getUniqueId());
                if (ps != null) {
                    double mult = 1.0;
                    if (ps.midBuff == MidBossBuff.FORTRESS) mult *= 0.78;
                    if (ps.rpgClass == DungeonEnums.RpgClass.BREAKER) mult *= 0.85;
                    event.setDamage(event.getDamage() * mult);
                }
            }
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        if (bossRigEngine.isManagedBoss(event.getEntity())) {
            event.getDrops().clear();
            event.setDroppedExp(0);
            sessionManager.onBossDeath(event.getEntity());
            return;
        }
        Player killer = event.getEntity().getKiller();
        if (killer != null && !killer.getWorld().getName().equalsIgnoreCase(dungeonWorldName)) {
            addLifeExp(killer, 2);
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player p = event.getEntity();
        DungeonSessionManager.DungeonInstance inst = sessionManager.getInstance(p.getUniqueId());
        if (inst == null) return;
        event.setKeepInventory(true);
        event.getDrops().clear();
        inst.recordDeath(p.getUniqueId());
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (p.isOnline() && sessionManager.isInDungeon(p)) {
                p.spigot().respawn();
                Location respawn = (inst.stage == DungeonSessionManager.Stage.ZONE3_FINALBOSS)
                        ? inst.layout.finalArenaEntry()
                        : inst.layout.spawnPoint();
                p.teleport(respawn);
            }
        }, 10L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        sessionManager.exitPlayerFromDungeon(event.getPlayer(), true);
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (!uiManager.isGuideNpc(event.getRightClicked())) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;
        uiManager.openHubGui(event.getPlayer());
        event.getPlayer().playSound(event.getPlayer().getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.3f);
    }

    @EventHandler
    public void onNpcDamage(EntityDamageEvent e) {
        if (uiManager.isGuideNpc(e.getEntity())) {
            e.setCancelled(true);
        } else if (bossRigEngine.isBossPuppet(e.getEntity()) && !(e instanceof EntityDamageByEntityEvent)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onNpcCombust(EntityCombustEvent e) {
        if (uiManager.isGuideNpc(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler
    public void onGuiDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof DungeonUiManager.DungeonGuiHolder) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onGuiClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof DungeonUiManager.DungeonGuiHolder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player player)) return;
        if (e.getClickedInventory() == null || !e.getClickedInventory().equals(e.getView().getTopInventory())) return;
        uiManager.handleClick(player, holder, e.getSlot(), e.isShiftClick());
    }

    // =========================================================================
    // 명령어 처리 (/던전 · /파티 · /던전npc · /던전관리)
    // =========================================================================
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if (cmd.equals("dungeon")) {
            if (!(sender instanceof Player p)) return true;
            if (args.length > 0 && (args[0].equals("퇴장") || args[0].equalsIgnoreCase("leave"))) {
                if (sessionManager.isInDungeon(p)) {
                    sessionManager.exitPlayerFromDungeon(p, true);
                    p.sendMessage(Component.text("[던전] 던전에서 퇴장하여 마을로 복귀했습니다.", NamedTextColor.YELLOW));
                } else if (p.getWorld().getName().equalsIgnoreCase(dungeonWorldName)) {
                    p.teleport(sessionManager.getSafeOverworldSpawn());
                    p.sendMessage(Component.text("[던전] 던전 월드에서 마을 스폰으로 안전하게 복귀했습니다!", NamedTextColor.GREEN));
                } else {
                    p.sendMessage(Component.text("[던전] 현재 던전 안에 있지 않습니다.", NamedTextColor.GRAY));
                }
                return true;
            }
            uiManager.openHubGui(p);
            return true;
        }
        if (cmd.equals("party")) {
            if (!(sender instanceof Player p)) return true;
            handlePartyCmd(p, args);
            return true;
        }
        if (cmd.equals("dungeonnpc")) {
            if (!(sender instanceof Player p) || !p.hasPermission("dungeonrpg.admin")) return true;
            if (args.length > 0 && (args[0].equals("소환") || args[0].equalsIgnoreCase("spawn"))) {
                uiManager.spawnGuideNpc(p);
            } else if (args.length > 0 && (args[0].equals("제거") || args[0].equalsIgnoreCase("remove"))) {
                uiManager.removeLookedGuideNpc(p);
            } else {
                p.sendMessage(Component.text("사용법: /던전npc <소환|제거>", NamedTextColor.RED));
            }
            return true;
        }
        if (cmd.equals("dungeonadmin")) {
            if (!sender.hasPermission("dungeonrpg.admin")) return true;
            handleAdminCmd(sender, args);
            return true;
        }
        return false;
    }

    private void handlePartyCmd(Player p, String[] args) {
        if (args.length == 0) {
            p.sendMessage(Component.text("사용법: /파티 <생성|초대 <닉>|수락|추방 <닉>|탈퇴|정보>", NamedTextColor.YELLOW));
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "생성", "create" -> sessionManager.createParty(p);
            case "초대", "invite" -> {
                if (args.length < 2) { p.sendMessage(Component.text("사용법: /파티 초대 <닉네임>", NamedTextColor.RED)); return; }
                Player t = Bukkit.getPlayer(args[1]);
                if (t == null) { p.sendMessage(Component.text("[파티] 해당 플레이어가 온라인이 아닙니다.", NamedTextColor.RED)); return; }
                sessionManager.invitePlayer(p, t);
            }
            case "수락", "accept" -> sessionManager.acceptInvite(p);
            case "추방", "kick" -> {
                if (args.length < 2) return;
                sessionManager.kickMember(p, args[1]);
            }
            case "탈퇴", "leave" -> sessionManager.leaveParty(p);
            case "정보", "info" -> {
                DungeonSessionManager.Party party = sessionManager.getParty(p.getUniqueId());
                if (party == null) {
                    p.sendMessage(Component.text("[파티] 소속된 파티가 없습니다. (/파티 생성)", NamedTextColor.GRAY));
                } else {
                    List<String> names = party.onlineMembers().stream()
                            .map(m -> m.getName() + (party.leader.equals(m.getUniqueId()) ? "(★)" : "")).toList();
                    p.sendMessage(Component.text("[파티 정보] (" + names.size() + "/" + maxPartySize + "): " + String.join(", ", names), NamedTextColor.AQUA));
                }
            }
            default -> p.sendMessage(Component.text("사용법: /파티 <생성|초대|수락|추방|탈퇴|정보>", NamedTextColor.YELLOW));
        }
    }

    private void handleAdminCmd(CommandSender sender, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(Component.text("사용법: /던전관리 <솔로모드|스킵|배율 <체력> <공격>|전체해금|쿨초기화|엘릭서지급|리로드>", NamedTextColor.YELLOW));
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "솔로모드", "solo" -> {
                soloMode = !soloMode;
                sender.sendMessage(Component.text("[던전관리] 솔로 테스트 모드: " + (soloMode ? "ON (1인 입장·해금/쿨 무시)" : "OFF (정식 2~4인 모드)"),
                        soloMode ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
            }
            case "스킵", "skip" -> {
                if (sender instanceof Player p) sessionManager.skipCurrentStage(p);
            }
            case "배율", "scale" -> {
                if (args.length < 3) {
                    sender.sendMessage(Component.text("사용법: /던전관리 배율 <체력배율> <공격배율> (현재 " + adminHpMult + "x / " + adminAtkMult + "x)", NamedTextColor.YELLOW));
                    return;
                }
                try {
                    adminHpMult = Math.max(0.1, Math.min(10.0, Double.parseDouble(args[1])));
                    adminAtkMult = Math.max(0.1, Math.min(10.0, Double.parseDouble(args[2])));
                    sender.sendMessage(Component.text("[던전관리] 보스 배율 설정: 체력 " + adminHpMult + "x · 공격 " + adminAtkMult + "x", NamedTextColor.GREEN));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Component.text("숫자를 올바르게 입력해 주세요!", NamedTextColor.RED));
                }
            }
            case "전체해금", "unlockall" -> {
                Player target = (args.length >= 2) ? Bukkit.getPlayer(args[1]) : (sender instanceof Player p ? p : null);
                if (target == null) return;
                for (DungeonTier t : DungeonTier.values()) unlockDungeon(target.getUniqueId(), t);
                sender.sendMessage(Component.text("[던전관리] " + target.getName() + "님의 8대 던전을 모두 해금했습니다!", NamedTextColor.GREEN));
            }
            case "쿨초기화", "resetcd" -> {
                Player target = (args.length >= 2) ? Bukkit.getPlayer(args[1]) : (sender instanceof Player p ? p : null);
                if (target == null) return;
                cooldownMap.remove(target.getUniqueId());
                dataDirty = true;
                sender.sendMessage(Component.text("[던전관리] " + target.getName() + "님의 모든 던전 쿨타임을 초기화했습니다!", NamedTextColor.GREEN));
            }
            case "엘릭서지급", "elixir" -> {
                if (!(sender instanceof Player p)) return;
                int cnt = 5;
                if (args.length >= 2) {
                    try { cnt = Math.max(1, Math.min(32, Integer.parseInt(args[1]))); } catch (NumberFormatException ignored) {}
                }
                p.getInventory().addItem(skillEngine.createElixir(cnt));
                p.sendMessage(Component.text("[던전관리] 즉시 회복 엘릭서 " + cnt + "개 지급 완료!", NamedTextColor.GREEN));
            }
            case "포인트지급", "addpts" -> {
                Player target = (args.length >= 2) ? Bukkit.getPlayer(args[1]) : (sender instanceof Player p ? p : null);
                int pts = 5;
                if (args.length >= 3) {
                    try { pts = Math.max(1, Math.min(35, Integer.parseInt(args[2]))); } catch (NumberFormatException ignored) {}
                }
                if (target != null) {
                    addLifeExp(target, pts * LIFE_EXP_PER_POINT);
                    sender.sendMessage(Component.text("[던전관리] " + target.getName() + "님에게 스탯 포인트 +" + pts + "pt 지급!", NamedTextColor.GREEN));
                }
            }
            case "모델목록", "models" -> {
                sender.sendMessage(Component.text("[BetterModel 연동 상태] " + betterModelBridge.getEngineType(), NamedTextColor.AQUA));
                List<String> loaded = betterModelBridge.listLoadedModels();
                if (loaded.isEmpty()) {
                    sender.sendMessage(Component.text("로드된 .bbmodel이 없습니다. plugins/BetterModel/models/ 에 .bbmodel을 넣고 /bm reload 하세요!", NamedTextColor.YELLOW));
                } else {
                    sender.sendMessage(Component.text("로드된 모델 (" + loaded.size() + "종): " + String.join(", ", loaded), NamedTextColor.GREEN));
                }
            }
            case "모델설정", "setmodel" -> {
                if (args.length < 3) {
                    sender.sendMessage(Component.text("사용법: /던전관리 모델설정 <1~8> <모델명|초기화>", NamedTextColor.YELLOW));
                    return;
                }
                DungeonTier t = DungeonTier.fromId(args[1]);
                if (t == null) { sender.sendMessage(Component.text("티어는 1~8 숫자로 입력해 주세요!", NamedTextColor.RED)); return; }
                String val = (args[2].equals("초기화") || args[2].equalsIgnoreCase("none")) ? "" : args[2];
                getConfig().set("bettermodel.boss-models.tier" + t.tier, val);
                saveConfig();
                sender.sendMessage(Component.text("[던전관리] T" + t.tier + " (" + t.bossName + ") 보스 모델 → "
                        + (val.isEmpty() ? "기본 내장 모델" : val) + " 저장 완료!", NamedTextColor.GREEN));
            }
            case "모델테스트", "testmodel" -> {
                if (!(sender instanceof Player p) || args.length < 2) {
                    sender.sendMessage(Component.text("사용법: /던전관리 모델테스트 <모델명>", NamedTextColor.YELLOW));
                    return;
                }
                if (!betterModelBridge.isAvailable()) {
                    p.sendMessage(Component.text("[오류] BetterModel 플러그인이 서버에 설치되어 있지 않습니다!", NamedTextColor.RED));
                    return;
                }
                Location spawnLoc = p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(4.0));
                LivingEntity dummy = (LivingEntity) p.getWorld().spawnEntity(spawnLoc, org.bukkit.entity.EntityType.HUSK);
                dummy.setAI(false);
                dummy.setSilent(true);
                dummy.setInvisible(true);
                if (betterModelBridge.attachModel(dummy, args[1])) {
                    p.sendMessage(Component.text("✦ [" + args[1] + "] 3D 모델 테스트 소환! (15초 뒤 자동 제거)", NamedTextColor.GREEN));
                    Bukkit.getScheduler().runTaskLater(this, () -> {
                        betterModelBridge.detachModel(dummy.getUniqueId());
                        if (dummy.isValid()) dummy.remove();
                    }, 300L);
                } else {
                    dummy.remove();
                    p.sendMessage(Component.text("[오류] '" + args[1] + "' 모델을 찾지 못했습니다! (/던전관리 모델목록 확인)", NamedTextColor.RED));
                }
            }
            case "스키매틱목록", "schematics" -> {
                sender.sendMessage(Component.text("[WorldEdit/FAWE 연동] " + (schematicBridge.isAvailable() ? "활성화됨 (ON)" : "미설치 (OFF)"),
                        schematicBridge.isAvailable() ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
                List<String> list = schematicBridge.listSchematics();
                if (list.isEmpty()) {
                    sender.sendMessage(Component.text("plugins/DungeonRPG/schematics/ 에 .schem 파일이 없습니다.", NamedTextColor.GRAY));
                } else {
                    sender.sendMessage(Component.text("인식된 .schem 맵 (" + list.size() + "개): " + String.join(", ", list), NamedTextColor.AQUA));
                }
            }
            case "스키매틱설정", "setschem" -> {
                if (args.length < 3) {
                    sender.sendMessage(Component.text("사용법: /던전관리 스키매틱설정 <1~8> <파일명.schem|초기화>", NamedTextColor.YELLOW));
                    return;
                }
                DungeonTier t = DungeonTier.fromId(args[1]);
                if (t == null) { sender.sendMessage(Component.text("티어는 1~8 숫자로 입력해 주세요!", NamedTextColor.RED)); return; }
                String val = (args[2].equals("초기화") || args[2].equalsIgnoreCase("none")) ? "" : args[2];
                getConfig().set("schematics.arenas.tier" + t.tier + ".file", val);
                saveConfig();
                sender.sendMessage(Component.text("[던전관리] T" + t.tier + " 던전 맵 스키매틱 → "
                        + (val.isEmpty() ? "기본 내장 맵" : val) + " 저장 완료!", NamedTextColor.GREEN));
            }
            case "리로드", "reload" -> {
                reloadConfig();
                loadSettings();
                betterModelBridge.detectEngine();
                schematicBridge.init();
                sender.sendMessage(Component.text("[던전관리] DungeonRPG config.yml & 모델/스키매틱 브리지 리로드 완료!", NamedTextColor.GREEN));
            }
            default -> sender.sendMessage(Component.text("사용법: /던전관리 <솔로모드|스킵|배율|전체해금|쿨초기화|엘릭서지급|리로드>", NamedTextColor.RED));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if (cmd.equals("party") && args.length == 1) {
            return List.of("생성", "초대", "수락", "추방", "탈퇴", "정보");
        }
        if (cmd.equals("dungeonnpc") && args.length == 1) {
            return List.of("소환", "제거");
        }
        if (cmd.equals("dungeonadmin") && args.length == 1) {
            return List.of("솔로모드", "스킵", "배율", "전체해금", "쿨초기화", "엘릭서지급", "포인트지급",
                    "모델목록", "모델설정", "모델테스트", "스키매틱목록", "스키매틱설정", "리로드");
        }
        return List.of();
    }

    // Getters
    public DungeonWorldBuilder getWorldBuilder() { return worldBuilder; }
    public BossRigEngine getBossRigEngine() { return bossRigEngine; }
    public ClassSkillEngine getSkillEngine() { return skillEngine; }
    public DungeonSessionManager getSessionManager() { return sessionManager; }
    public DungeonUiManager getUiManager() { return uiManager; }
    public CustomForgeBridge getForgeBridge() { return forgeBridge; }
    public BetterModelBridge getBetterModelBridge() { return betterModelBridge; }
    public SchematicArenaBridge getSchematicBridge() { return schematicBridge; }

    public String getConfiguredBossModel(DungeonTier tier, boolean finalBoss) {
        String path = (finalBoss ? "bettermodel.boss-models.tier" : "bettermodel.mid-boss-models.tier") + tier.tier;
        return getConfig().getString(path, "");
    }

    public File getSchematicFileForTier(DungeonTier tier) {
        String fileName = getConfig().getString("schematics.arenas.tier" + tier.tier + ".file", "");
        if (fileName == null || fileName.isBlank()) return null;
        return schematicBridge.getSchematicFile(fileName);
    }

    public double[] getSchematicOffset(DungeonTier tier, String key, double[] def) {
        List<Double> list = getConfig().getDoubleList("schematics.arenas.tier" + tier.tier + "." + key);
        if (list.size() >= 3) return new double[]{list.get(0), list.get(1), list.get(2)};
        return def;
    }
    public String getDungeonWorldName() { return dungeonWorldName; }
    public int getMinPartySize() { return minPartySize; }
    public int getMaxPartySize() { return maxPartySize; }
    public boolean isSoloMode() { return soloMode; }
    public long getElixirCraftCost() { return elixirCraftCost; }
    public int getElixirCooldownSec() { return elixirCooldownSec; }
    public double getElixirHealRatio() { return elixirHealRatio; }
    public long getCompassPrice() { return compassPrice; }
    public double getAdminHpMult() { return adminHpMult; }
    public double getAdminAtkMult() { return adminAtkMult; }
}
