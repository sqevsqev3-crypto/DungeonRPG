package com.example.dungeonrpg;

import com.example.dungeonrpg.DungeonEnums.Difficulty;
import com.example.dungeonrpg.DungeonEnums.DungeonTier;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.profile.PlayerTextures;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * BossRigEngine v2.0 — 7대 커스텀 스킨 Mannequin 보스 + 9종 360도 진짜 3D 큐보이드 복셀 모델!
 * - 회색 주민 코 소환사 / 화살 튕기는 Breeze 완전 삭제!
 * - 모든 최종 보스는 투사체(활/쇠뇌/삼지창) + 근접 공격 모두 100% 피격되는 전용 히트박스 사용!
 * - 화면 상단 보스 체력바 + 무력화 바 상시 동기화 보장!
 */
public final class BossRigEngine {

    public static final class ActiveBoss {
        public final LivingEntity entity;
        public final DungeonTier tier;
        public final Difficulty difficulty;
        public final boolean finalBoss;
        public final BossBar hpBar;
        public final BossBar staggerBar;
        public Mannequin puppet = null;
        public final List<Display> rigParts = new ArrayList<>();
        public final List<Location> dragonTrail = new ArrayList<>();
        public double stagger = 0.0;
        public final double staggerMax;
        public long groggyUntilMs = 0L;
        public long counterWindowUntilMs = 0L;
        public long nextPatternMs = 0L;
        public boolean phase2Triggered = false;
        public int patternTick = 0;
        public final Map<UUID, Integer> frozenHitsNeeded = new ConcurrentHashMap<>();
        public UUID shareTargetId = null;
        public long shareExplodeAtMs = 0L;
        public Location meteorTarget = null;
        public long meteorImpactAtMs = 0L;

        ActiveBoss(LivingEntity entity, DungeonTier tier, Difficulty difficulty, boolean finalBoss,
                   BossBar hpBar, BossBar staggerBar, double staggerMax) {
            this.entity = entity;
            this.tier = tier;
            this.difficulty = difficulty;
            this.finalBoss = finalBoss;
            this.hpBar = hpBar;
            this.staggerBar = staggerBar;
            this.staggerMax = staggerMax;
            this.nextPatternMs = System.currentTimeMillis() + 5_000L;
        }
    }

    private final DungeonRPGPlugin plugin;
    private final NamespacedKey bossTierKey;
    private final NamespacedKey bossPuppetKey;
    private final Map<UUID, ActiveBoss> activeBosses = new ConcurrentHashMap<>();

    public BossRigEngine(DungeonRPGPlugin plugin) {
        this.plugin = plugin;
        this.bossTierKey = new NamespacedKey("dungeonrpg", "boss_tier");
        this.bossPuppetKey = new NamespacedKey(plugin, "boss_visual_puppet");
    }

    public ActiveBoss getBoss(UUID entityId) {
        return activeBosses.get(entityId);
    }

    public boolean isManagedBoss(Entity e) {
        return e != null && activeBosses.containsKey(e.getUniqueId());
    }

    public boolean isBossPuppet(Entity e) {
        return e != null && e.getPersistentDataContainer().has(bossPuppetKey, PersistentDataType.BYTE);
    }

    public ActiveBoss findBossByPuppet(Entity puppet) {
        if (puppet == null) return null;
        for (ActiveBoss ab : activeBosses.values()) {
            if (ab.puppet != null && ab.puppet.getUniqueId().equals(puppet.getUniqueId())) {
                return ab;
            }
        }
        return null;
    }

    public ActiveBoss spawnMidBoss(Location loc, DungeonTier tier, Difficulty diff,
                                   double hpScale, double atkScale, List<Player> party) {
        World w = loc.getWorld();
        if (w == null) return null;
        loc.getChunk().load();

        // 투사체 반사가 없는 정직한 히트박스 몹 사용 (Breeze/Evoker 제외!)
        EntityType type = switch (tier) {
            case ANCIENT_GROVE -> EntityType.BOGGED;
            case SUNLIT_TOMB -> EntityType.HUSK;
            case ABYSSAL_SANCTUM -> EntityType.DROWNED;
            case FROSTPEAK_CITADEL -> EntityType.STRAY;
            case SOUL_CATACOMB, PHANTOM_CITADEL -> EntityType.WITHER_SKELETON;
            case DIVINITY_GATE -> EntityType.PIGLIN_BRUTE;
            case ASTRAL_SANCTUARY -> EntityType.SKELETON;
        };
        String midTitle = switch (tier) {
            case ANCIENT_GROVE -> "고대목 감시자";
            case SUNLIT_TOMB -> "태양 사막 수호병";
            case ABYSSAL_SANCTUM -> "심해 삼지창 근위병";
            case FROSTPEAK_CITADEL -> "빙하 처형자";
            case SOUL_CATACOMB -> "영혼 기사단장";
            case DIVINITY_GATE -> "황금 도가니 기사";
            case PHANTOM_CITADEL -> "몽환 수정 감시자";
            case ASTRAL_SANCTUARY -> "성좌 수호천사";
        };
        LivingEntity le = (LivingEntity) w.spawnEntity(loc, type);
        double maxHp = tier.baseBossHp * 0.45 * diff.hpMult * hpScale;
        double atk = tier.baseBossAtk * 0.72 * diff.atkMult * atkScale;
        configureBossEntity(le, "중간보스 · " + midTitle, maxHp, atk, 1.7, false, tier);

        BossBar hpBar = Bukkit.createBossBar("⚔ [중간보스] " + midTitle, BarColor.YELLOW, BarStyle.SEGMENTED_10);
        BossBar stagBar = Bukkit.createBossBar("◆ 무력화 게이지", BarColor.WHITE, BarStyle.SEGMENTED_6);
        hpBar.setVisible(true);
        stagBar.setVisible(true);
        for (Player p : party) {
            hpBar.addPlayer(p);
            stagBar.addPlayer(p);
        }
        ActiveBoss ab = new ActiveBoss(le, tier, diff, false, hpBar, stagBar, tier.baseStaggerMax * 0.6);
        String extMidModel = plugin.getConfiguredBossModel(tier, false);
        boolean attachedExt = extMidModel != null && !extMidModel.isBlank()
                && plugin.getBetterModelBridge().attachModel(le, extMidModel);
        if (attachedExt) {
            le.setInvisible(true);
        } else {
            attachMidBossRigParts(ab);
        }
        activeBosses.put(le.getUniqueId(), ab);
        return ab;
    }

    public ActiveBoss spawnFinalBoss(Location loc, DungeonTier tier, Difficulty diff,
                                     double hpScale, double atkScale, List<Player> party) {
        World w = loc.getWorld();
        if (w == null) return null;
        loc.getChunk().load();
        w.strikeLightningEffect(loc);
        w.spawnParticle(Particle.END_ROD, loc.clone().add(0, 3.0, 0), 80, 2.5, 3.8, 2.5, 0.20);

        // 모든 최종 보스 히트박스 = 투사체(활/쇠뇌/삼지창) + 근접 공격 100% 피격 가능한 투명 Husk!
        // 실제 외형은 커스텀 스킨 Mannequin + 360도 진짜 3D 큐보이드 복셀 모델로 완벽 렌더링!
        double scale = switch (tier) {
            case ANCIENT_GROVE, SUNLIT_TOMB -> 2.1;
            case ABYSSAL_SANCTUM, FROSTPEAK_CITADEL -> 2.25;
            case SOUL_CATACOMB -> 2.85;
            case DIVINITY_GATE -> 2.65;
            case PHANTOM_CITADEL -> 2.30;
            case ASTRAL_SANCTUARY -> 2.60;
        };

        LivingEntity le = (LivingEntity) w.spawnEntity(loc, EntityType.HUSK);
        double maxHp = tier.baseBossHp * diff.hpMult * hpScale;
        double atk = tier.baseBossAtk * diff.atkMult * atkScale;
        configureBossEntity(le, tier.bossName, maxHp, atk, scale, true, tier);
        le.setInvisible(true);
        le.setSilent(true);
        le.setCustomNameVisible(false); // 이름표는 Mannequin / 보스바가 깔끔하게 표시!
        if (tier == DungeonTier.ASTRAL_SANCTUARY) {
            le.setGravity(false);
        }

        BarColor barCol = switch (tier.tier) {
            case 8 -> BarColor.BLUE;
            case 7 -> BarColor.PURPLE;
            case 6 -> BarColor.YELLOW;
            case 5 -> BarColor.WHITE;
            default -> BarColor.RED;
        };
        BossBar hpBar = Bukkit.createBossBar("☠ [" + diff.label + " · T" + tier.tier + "] " + tier.bossName, barCol, BarStyle.SEGMENTED_20);
        BossBar stagBar = Bukkit.createBossBar("◆ 무력화 게이지 (파쇄자/파괴자 1.6x)", BarColor.YELLOW, BarStyle.SEGMENTED_10);
        hpBar.setVisible(true);
        stagBar.setVisible(true);
        stagBar.setProgress(0.0);
        for (Player p : party) {
            hpBar.addPlayer(p);
            stagBar.addPlayer(p);
        }

        ActiveBoss ab = new ActiveBoss(le, tier, diff, true, hpBar, stagBar, tier.baseStaggerMax * diff.hpMult * 0.75);
        String extModel = plugin.getConfiguredBossModel(tier, true);
        boolean attachedExt = extModel != null && !extModel.isBlank()
                && plugin.getBetterModelBridge().attachModel(le, extModel);
        if (!attachedExt) {
            attachFinalBossVisualRig(ab, scale);
        } else {
            le.setCustomNameVisible(true);
        }
        activeBosses.put(le.getUniqueId(), ab);
        return ab;
    }

    private void configureBossEntity(LivingEntity le, String name, double maxHp, double atk,
                                     double scale, boolean finalBoss, DungeonTier tier) {
        le.customName(Component.text(name, tier.color, TextDecoration.BOLD));
        le.setCustomNameVisible(!finalBoss);
        le.setRemoveWhenFarAway(false);
        le.setPersistent(true);

        setAttr(le, Attribute.MAX_HEALTH, maxHp);
        le.setHealth(maxHp);
        setAttr(le, Attribute.ATTACK_DAMAGE, atk);
        setAttr(le, Attribute.KNOCKBACK_RESISTANCE, finalBoss ? 0.94 : 0.65);
        setAttr(le, Attribute.SCALE, scale);
        setAttr(le, Attribute.MOVEMENT_SPEED, finalBoss ? 0.27 : 0.25);

        le.getPersistentDataContainer().set(bossTierKey, PersistentDataType.STRING,
                (finalBoss ? "FINAL_T" : "MINI_T") + tier.tier);
        le.addScoreboardTag(finalBoss ? "dungeon_boss" : "dungeon_miniboss");

        EntityEquipment eq = le.getEquipment();
        if (eq != null) {
            eq.clear();
            eq.setHelmetDropChance(0f);
            eq.setChestplateDropChance(0f);
            eq.setLeggingsDropChance(0f);
            eq.setBootsDropChance(0f);
            eq.setItemInMainHandDropChance(0f);
            eq.setItemInOffHandDropChance(0f);
        }
    }

    private void attachMidBossRigParts(ActiveBoss ab) {
        World w = ab.entity.getWorld();
        Location base = ab.entity.getLocation();
        switch (ab.tier) {
            case ANCIENT_GROVE -> ab.rigParts.add(spawnModelDisplay(w, base, Material.DIAMOND_AXE, null, 2.5f));
            case SUNLIT_TOMB -> ab.rigParts.add(spawnModelDisplay(w, base, Material.GOLDEN_SWORD, null, 2.6f));
            case ABYSSAL_SANCTUM -> ab.rigParts.add(spawnModelDisplay(w, base, Material.TRIDENT, null, 2.8f));
            case FROSTPEAK_CITADEL -> ab.rigParts.add(spawnModelDisplay(w, base, Material.BLUE_ICE, null, 2.2f));
            case SOUL_CATACOMB -> ab.rigParts.add(spawnModelDisplay(w, base, Material.IRON_AXE, "mid_halberd", 3.4f));
            case DIVINITY_GATE -> ab.rigParts.add(spawnModelDisplay(w, base, Material.GOLDEN_SWORD, "mid_spear", 3.6f));
            case PHANTOM_CITADEL -> ab.rigParts.add(spawnModelDisplay(w, base, Material.AMETHYST_CLUSTER, "mid_orb_crown", 3.2f));
            case ASTRAL_SANCTUARY -> ab.rigParts.add(spawnModelDisplay(w, base, Material.END_ROD, "mid_wings", 4.0f));
        }
    }

    /**
     * 8대 최종 보스 커스텀 스킨 Mannequin + 360도 진짜 3D 다중 큐보이드 복셀 모델 장착!
     */
    private void attachFinalBossVisualRig(ActiveBoss ab, double scale) {
        World w = ab.entity.getWorld();
        Location base = ab.entity.getLocation();

        if (ab.tier != DungeonTier.ASTRAL_SANCTUARY) {
            String skinPath = switch (ab.tier) {
                case ANCIENT_GROVE -> "entity/boss_sylvanus";
                case SUNLIT_TOMB -> "entity/boss_anubis";
                case ABYSSAL_SANCTUM -> "entity/boss_leviathan";
                case FROSTPEAK_CITADEL -> "entity/boss_boreas";
                case SOUL_CATACOMB -> "entity/boss_colossus";
                case DIVINITY_GATE -> "entity/boss_radahn";
                default -> "entity/boss_brelshaza";
            };
            ab.puppet = w.spawn(base, Mannequin.class, m -> {
                m.setImmovable(true);
                m.setInvulnerable(false); // 화살이 튕기지 않고 보스 본체로 피해 포워딩되도록 허용!
                m.setSilent(true);
                m.setCollidable(false);
                m.setGravity(false);
                m.customName(Component.text("☠ " + ab.tier.bossName, ab.tier.color, TextDecoration.BOLD));
                m.setCustomNameVisible(true);
                m.setDescription(Component.text("T" + ab.tier.tier + " · " + ab.difficulty.label + " 최종 보스", NamedTextColor.GOLD));
                setAttr(m, Attribute.SCALE, scale);
                m.setProfile(ResolvableProfile.resolvableProfile()
                        .skinPatch(p -> p
                                .body(Key.key("customforge", skinPath))
                                .model(PlayerTextures.SkinModel.CLASSIC))
                        .build());
                m.getPersistentDataContainer().set(bossPuppetKey, PersistentDataType.BYTE, (byte) 1);
            });
        }

        // 티어별 360도 진짜 3D 큐보이드 복셀 파츠 장착!
        switch (ab.tier) {
            case ANCIENT_GROVE -> {
                ab.rigParts.add(spawnModelDisplay(w, base, Material.OAK_LOG, "boss_3d_radahn_helm", 2.2f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.DIAMOND_AXE, "boss_3d_colossus_sword", 2.6f));
            }
            case SUNLIT_TOMB -> {
                ab.rigParts.add(spawnModelDisplay(w, base, Material.GOLDEN_HELMET, "boss_3d_radahn_helm", 2.4f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.GOLDEN_SWORD, "boss_3d_brel_staff", 2.8f));
            }
            case ABYSSAL_SANCTUM -> {
                ab.rigParts.add(spawnModelDisplay(w, base, Material.PRISMARINE, "boss_3d_brel_crown", 2.5f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.TRIDENT, "boss_3d_colossus_sword", 3.0f));
            }
            case FROSTPEAK_CITADEL -> {
                ab.rigParts.add(spawnModelDisplay(w, base, Material.BLUE_ICE, "boss_3d_brel_crown", 2.6f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.DIAMOND_SWORD, "boss_3d_colossus_sword", 3.2f));
            }
            case SOUL_CATACOMB -> {
                // T5 스켈레톤 콜로서스: 0=가시 뼈 어깨갑주, 1=3D 영혼대검, 2=3D 영혼구체!
                ab.rigParts.add(spawnModelDisplay(w, base, Material.BONE_BLOCK, "boss_3d_colossus_armor", 2.9f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.NETHERITE_SWORD, "boss_3d_colossus_sword", 3.4f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.HEART_OF_THE_SEA, "boss_3d_colossus_orb", 2.2f));
            }
            case DIVINITY_GATE -> {
                // T6 약속된 패왕 라단: 0=3D 황금 쌍뿔 투구, 1=우측 곡선 쌍대검, 2=좌측 곡선 쌍대검!
                ab.rigParts.add(spawnModelDisplay(w, base, Material.GOLDEN_HELMET, "boss_3d_radahn_helm", 2.7f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.GOLDEN_SWORD, "boss_3d_radahn_sword", 3.4f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.GOLDEN_SWORD, "boss_3d_radahn_sword", 3.4f));
            }
            case PHANTOM_CITADEL -> {
                // T7 몽환 여제 아브렐슈드: 0=3D 4갈래 보랏빛 뿔 왕관, 1=좌 공전 초승달 지팡이, 2=우 공전 초승달 지팡이!
                ab.rigParts.add(spawnModelDisplay(w, base, Material.AMETHYST_SHARD, "boss_3d_brel_crown", 2.5f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.END_ROD, "boss_3d_brel_staff", 2.4f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.END_ROD, "boss_3d_brel_staff", 2.4f));
            }
            case ASTRAL_SANCTUARY -> {
                // T8 성좌의 창세 천룡: 0=3D 조각 용 두상 + 1~10=10마디 입체 별빛 비늘 몸통!
                ab.rigParts.add(spawnModelDisplay(w, base, Material.NETHER_STAR, "boss_3d_dragon_head", 4.2f));
                for (int i = 0; i < 10; i++) {
                    float sz = 3.5f - i * 0.22f;
                    ab.rigParts.add(spawnModelDisplay(w, base, Material.LAPIS_BLOCK, "boss_3d_dragon_body", sz));
                    ab.dragonTrail.add(base.clone().add(0, 4.5, i * 1.5));
                }
            }
        }
    }

    private ItemDisplay spawnModelDisplay(World w, Location loc, Material fallback, String modelId, float scale) {
        ItemStack stack = new ItemStack(fallback);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null && modelId != null && !modelId.isBlank()) {
            meta.setItemModel(new NamespacedKey("customforge", modelId));
            stack.setItemMeta(meta);
        }
        return w.spawn(loc, ItemDisplay.class, d -> {
            d.setItemStack(stack);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(2);
            d.setTransformation(new Transformation(
                    new Vector3f(0, 0, 0),
                    new AxisAngle4f(0, 0, 1, 0),
                    new Vector3f(scale, scale, scale),
                    new AxisAngle4f(0, 0, 1, 0)
            ));
        });
    }

    // =========================================================================
    // 2틱(0.1초)마다 보스 마네킹 + 3D 조각 리그 동기화 + 상단 보스바 갱신 + 기믹 실행
    // =========================================================================
    public void tickAllBosses(Map<UUID, List<Player>> bossParties) {
        long now = System.currentTimeMillis();
        List<UUID> toClean = new ArrayList<>();

        for (ActiveBoss ab : activeBosses.values()) {
            LivingEntity le = ab.entity;
            if (!le.isValid() || le.isDead()) {
                toClean.add(le.getUniqueId());
                continue;
            }
            List<Player> party = bossParties.getOrDefault(le.getUniqueId(), List.of());

            // 화면 상단 보스 체력바 & 무력화 바 상시 표시 보장!
            for (Player p : party) {
                if (!ab.hpBar.getPlayers().contains(p)) ab.hpBar.addPlayer(p);
                if (!ab.staggerBar.getPlayers().contains(p)) ab.staggerBar.addPlayer(p);
            }
            updateBossBars(ab, now);
            syncRigAnimation(ab, party, now);

            if (party.isEmpty()) continue;

            if (now < ab.groggyUntilMs) {
                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 10, 10, false, false, false));
                if (ab.patternTick % 5 == 0) {
                    le.getWorld().spawnParticle(Particle.CRIT, le.getLocation().add(0, 3.0, 0), 12, 0.9, 0.5, 0.9, 0.05);
                }
                ab.patternTick++;
                continue;
            }

            tickOngoingGimmicks(ab, party, now);

            AttributeInstance maxA = le.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxA != null ? maxA.getValue() : 100.0;
            if (ab.finalBoss && !ab.phase2Triggered && le.getHealth() <= maxHp * 0.50) {
                ab.phase2Triggered = true;
                triggerPhase2Awakening(ab, party);
            }

            if (now >= ab.nextPatternMs) {
                long cd = ab.phase2Triggered ? 6_000L : 8_000L;
                ab.nextPatternMs = now + cd;
                executeBossPattern(ab, party, now);
            }
            ab.patternTick++;
        }

        for (UUID id : toClean) {
            cleanupBoss(id);
        }
    }

    private void syncRigAnimation(ActiveBoss ab, List<Player> party, long now) {
        LivingEntity le = ab.entity;
        Location base = le.getLocation();
        World w = base.getWorld();
        if (w == null) return;
        double t = ab.patternTick * 0.16;

        // 가장 가까운 파티원을 바라보도록 Yaw 계산
        float yaw = base.getYaw();
        if (!party.isEmpty()) {
            Player nearest = party.get(0);
            Vector look = nearest.getLocation().toVector().subtract(base.toVector());
            if (look.lengthSquared() > 0.1) {
                yaw = (float) Math.toDegrees(Math.atan2(-look.getX(), look.getZ()));
            }
        }
        Location oriented = base.clone();
        oriented.setYaw(yaw);
        oriented.setPitch(0f);

        float yawRad = (float) Math.toRadians(yaw);
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);

        // 중간보스 고유 3D 파츠
        if (!ab.finalBoss) {
            if (!ab.rigParts.isEmpty()) {
                Display part = ab.rigParts.get(0);
                Location pLoc = (ab.tier == DungeonTier.PHANTOM_CITADEL)
                        ? oriented.clone().add(0, 3.6 + Math.sin(t) * 0.25, 0)
                        : (ab.tier == DungeonTier.ASTRAL_SANCTUARY
                        ? oriented.clone().add(-fwdX * 0.7, 2.4 + Math.sin(t) * 0.2, -fwdZ * 0.7)
                        : oriented.clone().add(rightX * 1.4 + fwdX * 0.5, 2.3 + Math.sin(t) * 0.25, rightZ * 1.4 + fwdZ * 0.5));
                part.teleport(pLoc);
            }
            return;
        }

        // 커스텀 스킨 Mannequin 보스 본체 동기화!
        if (ab.puppet != null && ab.puppet.isValid()) {
            double hoverY = (ab.tier == DungeonTier.PHANTOM_CITADEL) ? (0.45 + Math.sin(t) * 0.22) : 0.0;
            ab.puppet.teleport(oriented.clone().add(0, hoverY, 0));
        }

        switch (ab.tier) {
            case SOUL_CATACOMB -> {
                if (ab.rigParts.size() >= 3) {
                    // 0: 3D 가시 뼈 어깨갑주, 1: 오른손 3D 영혼대검, 2: 왼손 3D 영혼구체
                    ab.rigParts.get(0).teleport(oriented.clone().add(0, 2.8, 0));
                    ab.rigParts.get(1).teleport(oriented.clone().add(rightX * 2.1 + fwdX * 0.7, 2.6 + Math.sin(t) * 0.35, rightZ * 2.1 + fwdZ * 0.7));
                    Location orbLoc = oriented.clone().add(-rightX * 2.1 + fwdX * 0.9, 3.1 + Math.cos(t * 1.4) * 0.25, -rightZ * 2.1 + fwdZ * 0.9);
                    orbLoc.setYaw((float) ((ab.patternTick * 12) % 360));
                    ab.rigParts.get(2).teleport(orbLoc);
                    if (ab.patternTick % 2 == 0) w.spawnParticle(Particle.SOUL_FIRE_FLAME, orbLoc, 5, 0.45, 0.45, 0.45, 0.02);
                }
            }
            case DIVINITY_GATE -> {
                if (ab.rigParts.size() >= 3) {
                    // 0: 3D 황금 쌍뿔 투구, 1: 우측 곡선 대검, 2: 좌측 곡선 대검
                    ab.rigParts.get(0).teleport(oriented.clone().add(0, 4.15, 0));
                    double swing = Math.sin(t * 1.2) * 0.28;
                    Location rSword = oriented.clone().add(rightX * 2.2 + fwdX * 0.7, 2.3 + swing, rightZ * 2.2 + fwdZ * 0.7);
                    Location lSword = oriented.clone().add(-rightX * 2.2 + fwdX * 0.7, 2.3 - swing, -rightZ * 2.2 + fwdZ * 0.7);
                    lSword.setYaw(yaw + 180f);
                    ab.rigParts.get(1).teleport(rSword);
                    ab.rigParts.get(2).teleport(lSword);
                    if (ab.patternTick % 2 == 0) w.spawnParticle(Particle.END_ROD, oriented.clone().add(0, 4.5, 0), 4, 1.0, 0.5, 1.0, 0.02);
                }
            }
            case PHANTOM_CITADEL -> {
                if (ab.rigParts.size() >= 3) {
                    // 0: 3D 4갈래 보랏빛 뿔 왕관 (여제 머리 바로 위!), 1/2: 공전하는 3D 초승달 지팡이 2자루!
                    double hoverY = 0.45 + Math.sin(t) * 0.22;
                    ab.rigParts.get(0).teleport(oriented.clone().add(0, 4.25 + hoverY, 0));
                    double ox = Math.cos(t * 0.85) * 2.6;
                    double oz = Math.sin(t * 0.85) * 2.6;
                    Location s1 = oriented.clone().add(ox, 2.7 + hoverY + Math.sin(t * 1.4) * 0.35, oz);
                    Location s2 = oriented.clone().add(-ox, 2.7 + hoverY - Math.sin(t * 1.4) * 0.35, -oz);
                    s1.setYaw((float) ((ab.patternTick * 6) % 360));
                    s2.setYaw((float) ((ab.patternTick * 6 + 180) % 360));
                    ab.rigParts.get(1).teleport(s1);
                    ab.rigParts.get(2).teleport(s2);
                    if (ab.patternTick % 2 == 0) {
                        w.spawnParticle(Particle.DRAGON_BREATH, oriented.clone().add(0, 2.0 + hoverY, 0), 6, 1.2, 0.9, 1.2, 0.01);
                        w.spawnParticle(Particle.PORTAL, s1, 4, 0.3, 0.4, 0.3, 0.05);
                        w.spawnParticle(Particle.PORTAL, s2, 4, 0.3, 0.4, 0.3, 0.05);
                    }
                }
            }
            case ASTRAL_SANCTUARY -> {
                // T8 성좌의 창세 천룡: 3D 조각 용 머리 + 10마디 S자 유영 비늘 몸통!
                if (!ab.rigParts.isEmpty() && !party.isEmpty()) {
                    Player focus = party.get(0);
                    double orbitAng = t * 0.32;
                    double orbitR = 11.5;
                    Location targetHead = focus.getLocation().add(
                            Math.cos(orbitAng) * orbitR,
                            5.0 + Math.sin(t * 0.85) * 1.6,
                            Math.sin(orbitAng) * orbitR
                    );
                    Vector move = targetHead.toVector().subtract(base.toVector());
                    float headYaw = yaw;
                    if (move.lengthSquared() > 0.2) {
                        Vector dir = move.clone().normalize();
                        headYaw = (float) Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ()));
                        Location next = base.clone().add(dir.multiply(Math.min(1.15, move.length() * 0.22)));
                        next.setYaw(headYaw);
                        le.teleport(next);
                        base = next;
                    }
                    Location headLoc = base.clone().add(0, 1.0, 0);
                    headLoc.setYaw(headYaw);
                    ab.rigParts.get(0).teleport(headLoc);

                    ab.dragonTrail.add(0, headLoc.clone());
                    while (ab.dragonTrail.size() > 44) ab.dragonTrail.remove(ab.dragonTrail.size() - 1);
                    for (int i = 1; i < ab.rigParts.size(); i++) {
                        int idx = Math.min(ab.dragonTrail.size() - 1, i * 3);
                        Location segLoc = ab.dragonTrail.get(idx).clone();
                        segLoc.add(0, Math.sin(t * 1.3 - i * 0.55) * 0.45, 0);
                        ab.rigParts.get(i).teleport(segLoc);
                    }
                    if (ab.patternTick % 2 == 0) {
                        w.spawnParticle(Particle.END_ROD, headLoc, 8, 1.8, 1.2, 1.8, 0.03);
                        w.spawnParticle(Particle.SOUL_FIRE_FLAME, headLoc, 5, 1.4, 0.8, 1.4, 0.02);
                    }
                }
            }
            default -> {
                // T1~T4 커스텀 마네킹 보스 3D 왕관/무기 파츠 동기화!
                if (ab.rigParts.size() >= 2) {
                    ab.rigParts.get(0).teleport(oriented.clone().add(0, 3.8, 0));
                    ab.rigParts.get(1).teleport(oriented.clone().add(rightX * 1.7 + fwdX * 0.6, 2.2 + Math.sin(t) * 0.25, rightZ * 1.7 + fwdZ * 0.6));
                }
            }
        }
    }

    private void executeBossPattern(ActiveBoss ab, List<Player> party, long now) {
        LivingEntity boss = ab.entity;
        World w = boss.getWorld();
        plugin.getBetterModelBridge().playAnimation(boss.getUniqueId(), "skill", "cast", "attack", "slash", "roar");
        Player target = party.get(ThreadLocalRandom.current().nextInt(party.size()));
        int roll = ThreadLocalRandom.current().nextInt(3);

        if (roll == 0 && ab.finalBoss) {
            ab.counterWindowUntilMs = now + 2_200L;
            w.spawnParticle(Particle.SOUL_FIRE_FLAME, boss.getLocation().add(0, 2.4, 0), 50, 1.5, 1.5, 1.5, 0.14);
            for (Player p : party) {
                p.playSound(p.getLocation(), Sound.BLOCK_BELL_RESONATE, 1.0f, 1.6f);
                p.sendActionBar(Component.text("⚡ [푸른 섬광! 카운터 스킬(2·3번)로 지금 타격하세요!]", NamedTextColor.AQUA, TextDecoration.BOLD));
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!boss.isValid() || boss.isDead() || System.currentTimeMillis() < ab.groggyUntilMs) return;
                if (ab.counterWindowUntilMs > 0L) {
                    ab.counterWindowUntilMs = 0L;
                    dealBossAoe(ab, boss.getLocation(), 9.0, ab.tier.baseBossAtk * ab.difficulty.atkMult * 1.45, party, Particle.EXPLOSION);
                }
            }, 46L);
            return;
        }

        if (roll == 1) {
            switch (ab.tier) {
                case FROSTPEAK_CITADEL -> {
                    ab.frozenHitsNeeded.put(target.getUniqueId(), 3);
                    target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 140, 10));
                    target.setFreezeTicks(200);
                    broadcastParty(party, Component.text("❄ [동결 구출!] ", NamedTextColor.AQUA, TextDecoration.BOLD)
                            .append(Component.text(target.getName() + "님이 빙결되었습니다! 파티원이 3회 타격해 구출하세요!", NamedTextColor.WHITE)));
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (ab.frozenHitsNeeded.remove(target.getUniqueId()) != null && target.isOnline()) {
                            target.damage(ab.tier.baseBossAtk * ab.difficulty.atkMult * 1.5, boss);
                            target.getWorld().spawnParticle(Particle.SNOWFLAKE, target.getLocation().add(0, 1, 0), 40, 1.2, 1.0, 1.2, 0.1);
                            broadcastParty(party, Component.text("✖ 빙결 구출 실패! 얼음 파쇄 피해!", NamedTextColor.RED));
                        }
                    }, 100L);
                }
                case ABYSSAL_SANCTUM, DIVINITY_GATE, ASTRAL_SANCTUARY -> {
                    ab.shareTargetId = target.getUniqueId();
                    ab.shareExplodeAtMs = now + 3_500L;
                    broadcastParty(party, Component.text("☀ [협동 쉐어!] ", NamedTextColor.GOLD, TextDecoration.BOLD)
                            .append(Component.text(target.getName() + "님 주변 황금 고리 안에 모두 모이세요! (3.5초)", NamedTextColor.YELLOW)));
                }
                case SOUL_CATACOMB -> {
                    spawnTelegraphRing(target.getLocation(), 5.5, Color.AQUA, 36);
                    broadcastParty(party, Component.text("☠ [영혼대검 내려찍기!] 바닥 푸른 원 밖으로 피하세요!", NamedTextColor.AQUA, TextDecoration.BOLD));
                    Location impact = target.getLocation().clone();
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!boss.isValid() || boss.isDead()) return;
                        dealBossAoe(ab, impact, 5.5, ab.tier.baseBossAtk * ab.difficulty.atkMult * 1.65, party, Particle.SOUL_FIRE_FLAME);
                    }, 40L);
                }
                case PHANTOM_CITADEL -> {
                    ab.meteorTarget = target.getLocation().clone();
                    ab.meteorImpactAtMs = now + 3_000L;
                    spawnTelegraphRing(ab.meteorTarget, 6.5, Color.PURPLE, 55);
                    broadcastParty(party, Component.text("✦ [몽환 차원 메테오!] ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                            .append(Component.text("보랏빛 원 밖으로 즉시 이탈하세요! (3초)", NamedTextColor.WHITE)));
                }
                default -> {
                    Location impact = target.getLocation().clone();
                    spawnTelegraphRing(impact, 5.0, Color.RED, 38);
                    broadcastParty(party, Component.text("⚠ [위험 장판!] 붉은 원 밖으로 회피하세요!", NamedTextColor.RED, TextDecoration.BOLD));
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!boss.isValid() || boss.isDead()) return;
                        dealBossAoe(ab, impact, 5.0, ab.tier.baseBossAtk * ab.difficulty.atkMult * 1.4, party, Particle.FLAME);
                    }, 42L);
                }
            }
            return;
        }

        if (ab.tier == DungeonTier.DIVINITY_GATE) {
            broadcastParty(party, Component.text("⚔ [패왕의 중력 파동!] 끌어당김 직후 2번 이동기로 이탈하세요!", NamedTextColor.GOLD, TextDecoration.BOLD));
            for (Player p : party) {
                Vector pull = boss.getLocation().toVector().subtract(p.getLocation().toVector());
                if (pull.lengthSquared() > 0.5) p.setVelocity(pull.normalize().multiply(0.95).setY(0.35));
            }
            Location center = boss.getLocation().clone();
            spawnTelegraphRing(center, 7.5, Color.ORANGE, 42);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!boss.isValid() || boss.isDead()) return;
                dealBossAoe(ab, center, 7.5, ab.tier.baseBossAtk * ab.difficulty.atkMult * 1.75, party, Particle.FLAME);
            }, 44L);
        } else {
            List<Location> spots = new ArrayList<>();
            for (Player p : party) {
                Location l = p.getLocation().clone();
                spots.add(l);
                spawnTelegraphRing(l, 4.0, Color.RED, 38);
            }
            broadcastParty(party, Component.text("⚠ [연쇄 폭격!] 발밑 경고 원을 회피하세요!", NamedTextColor.RED));
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!boss.isValid() || boss.isDead()) return;
                for (Location l : spots) {
                    dealBossAoe(ab, l, 4.0, ab.tier.baseBossAtk * ab.difficulty.atkMult * 1.3, party, Particle.EXPLOSION);
                }
            }, 40L);
        }
    }

    private void tickOngoingGimmicks(ActiveBoss ab, List<Player> party, long now) {
        if (ab.shareTargetId != null) {
            Player anchor = Bukkit.getPlayer(ab.shareTargetId);
            if (anchor == null || !anchor.isOnline()) {
                ab.shareTargetId = null;
            } else {
                drawRing(anchor.getLocation(), 4.5, Color.YELLOW);
                if (now >= ab.shareExplodeAtMs) {
                    ab.shareTargetId = null;
                    List<Player> inside = new ArrayList<>();
                    for (Player p : party) {
                        if (p.getWorld().equals(anchor.getWorld()) && p.getLocation().distanceSquared(anchor.getLocation()) <= 4.8 * 4.8) {
                            inside.add(p);
                        }
                    }
                    int count = Math.max(1, inside.size());
                    double splitDmg = (ab.tier.baseBossAtk * ab.difficulty.atkMult * 2.4) / count;
                    for (Player p : inside) {
                        p.damage(splitDmg, ab.entity);
                        p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.3f);
                    }
                    anchor.getWorld().spawnParticle(Particle.END_ROD, anchor.getLocation().add(0, 1, 0), 40, 2.0, 1.0, 2.0, 0.15);
                    broadcastParty(party, Component.text("☀ [쉐어 완료] " + count + "명 분담! (인당 피해 " + String.format("%.1f", splitDmg) + ")", NamedTextColor.GOLD));
                }
            }
        }
        if (ab.meteorTarget != null && now >= ab.meteorImpactAtMs) {
            Location imp = ab.meteorTarget;
            ab.meteorTarget = null;
            dealBossAoe(ab, imp, 6.5, ab.tier.baseBossAtk * ab.difficulty.atkMult * 1.9, party, Particle.DRAGON_BREATH);
        }
        for (UUID uid : ab.frozenHitsNeeded.keySet()) {
            Player fp = Bukkit.getPlayer(uid);
            if (fp != null && fp.isOnline()) {
                fp.getWorld().spawnParticle(Particle.SNOWFLAKE, fp.getLocation().add(0, 1.1, 0), 12, 0.5, 0.7, 0.5, 0.01);
            }
        }
    }

    private void triggerPhase2Awakening(ActiveBoss ab, List<Player> party) {
        plugin.getBetterModelBridge().playAnimation(ab.entity.getUniqueId(), "roar", "phase2", "skill", "cast");
        Location loc = ab.entity.getLocation();
        loc.getWorld().strikeLightningEffect(loc);
        loc.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, loc.clone().add(0, 2.5, 0), 75, 2.5, 2.0, 2.5, 0.25);
        for (Player p : party) {
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.9f, 0.85f);
            p.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.DARK_RED));
            p.sendMessage(Component.text("🔥 [2페이즈 각성!] ", NamedTextColor.RED, TextDecoration.BOLD)
                    .append(Component.text(ab.tier.bossName + "이(가) 진정한 힘을 해방합니다! 패턴 가속!", NamedTextColor.GOLD)));
            p.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.DARK_RED));
        }
    }

    public boolean tryRescueFrozenAlly(Player rescuer, Player victim) {
        for (ActiveBoss ab : activeBosses.values()) {
            Integer rem = ab.frozenHitsNeeded.get(victim.getUniqueId());
            if (rem != null) {
                int next = rem - 1;
                if (next <= 0) {
                    ab.frozenHitsNeeded.remove(victim.getUniqueId());
                    victim.removePotionEffect(PotionEffectType.SLOWNESS);
                    victim.setFreezeTicks(0);
                    victim.playSound(victim.getLocation(), Sound.BLOCK_GLASS_BREAK, 1.0f, 1.3f);
                    rescuer.sendMessage(Component.text("❄ " + victim.getName() + "님을 빙결에서 구출했습니다!", NamedTextColor.AQUA));
                    victim.sendMessage(Component.text("❄ " + rescuer.getName() + "님이 구출해 주었습니다!", NamedTextColor.GREEN));
                } else {
                    ab.frozenHitsNeeded.put(victim.getUniqueId(), next);
                    victim.playSound(victim.getLocation(), Sound.BLOCK_GLASS_HIT, 0.9f, 1.5f);
                    rescuer.sendActionBar(Component.text("❄ 빙결 해빙까지 " + next + "타 남음!", NamedTextColor.AQUA));
                }
                return true;
            }
        }
        return false;
    }

    public boolean applyStaggerAndCounter(ActiveBoss ab, Player attacker, double staggerAmt, boolean canCounter, List<Player> party) {
        long now = System.currentTimeMillis();
        if (canCounter && now < ab.counterWindowUntilMs) {
            ab.counterWindowUntilMs = 0L;
            ab.groggyUntilMs = now + 4_000L;
            plugin.getBetterModelBridge().playAnimation(ab.entity.getUniqueId(), "stun", "groggy", "hit");
            ab.entity.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, ab.entity.getLocation().add(0, 2.0, 0), 45, 1.2, 1.2, 1.2, 0.2);
            for (Player p : party) p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.5f);
            broadcastParty(party, Component.text("⚡ [카운터 성공!!] ", NamedTextColor.AQUA, TextDecoration.BOLD)
                    .append(Component.text(attacker.getName() + "님이 보스 패턴을 차단했습니다! (4초 스턴 · 피해 +25%)", NamedTextColor.GOLD)));
            return true;
        }
        if (now >= ab.groggyUntilMs) {
            ab.stagger += staggerAmt;
            if (ab.stagger >= ab.staggerMax) {
                ab.stagger = 0.0;
                ab.groggyUntilMs = now + 5_000L;
                plugin.getBetterModelBridge().playAnimation(ab.entity.getUniqueId(), "stun", "groggy", "hit");
                ab.entity.getWorld().spawnParticle(Particle.EXPLOSION, ab.entity.getLocation().add(0, 2.0, 0), 3, 1.0, 0.8, 1.0, 0.05);
                for (Player p : party) p.playSound(p.getLocation(), Sound.ENTITY_IRON_GOLEM_DEATH, 0.9f, 0.7f);
                broadcastParty(party, Component.text("💥 [무력화 성공!!] ", NamedTextColor.GOLD, TextDecoration.BOLD)
                        .append(Component.text("보스가 5초간 무력화 상태에 빠집니다! 극딜 타이밍!", NamedTextColor.YELLOW)));
            }
        }
        return false;
    }

    public boolean isGroggy(ActiveBoss ab) {
        return ab != null && System.currentTimeMillis() < ab.groggyUntilMs;
    }

    private void dealBossAoe(ActiveBoss ab, Location center, double radius, double dmg, List<Player> party, Particle particle) {
        World w = center.getWorld();
        if (w == null) return;
        w.spawnParticle(particle, center.clone().add(0, 0.8, 0), 45, radius * 0.45, 0.8, radius * 0.45, 0.08);
        w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 0.9f);
        double r2 = radius * radius;
        for (Player p : party) {
            if (p.isOnline() && p.getWorld().equals(w) && p.getLocation().distanceSquared(center) <= r2) {
                p.damage(dmg, ab.entity);
            }
        }
    }

    private void spawnTelegraphRing(Location center, double radius, Color color, int durationTicks) {
        for (int t = 0; t < durationTicks; t += 4) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> drawRing(center, radius, color), t);
        }
    }

    private void drawRing(Location center, double radius, Color color) {
        World w = center.getWorld();
        if (w == null) return;
        Particle.DustOptions dust = new Particle.DustOptions(color, 1.6f);
        for (int a = 0; a < 360; a += 15) {
            double rad = Math.toRadians(a);
            w.spawnParticle(Particle.DUST,
                    center.getX() + Math.cos(rad) * radius,
                    center.getY() + 0.2,
                    center.getZ() + Math.sin(rad) * radius,
                    1, 0, 0, 0, 0, dust);
        }
    }

    private void updateBossBars(ActiveBoss ab, long now) {
        AttributeInstance maxA = ab.entity.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxA != null ? Math.max(1.0, maxA.getValue()) : 100.0;
        double curHp = Math.max(0.0, ab.entity.getHealth());
        double hpPct = Math.max(0.0, Math.min(1.0, curHp / maxHp));
        ab.hpBar.setTitle(String.format("☠ [%s · T%d] %s  (%,.0f / %,.0f HP · %.0f%%)",
                ab.difficulty.label, ab.tier.tier, ab.tier.bossName, curHp, maxHp, hpPct * 100.0));
        ab.hpBar.setProgress(hpPct);

        if (now < ab.groggyUntilMs) {
            ab.staggerBar.setTitle("💥 [무력화 중!] 모든 피해 +25%");
            ab.staggerBar.setColor(BarColor.GREEN);
            ab.staggerBar.setProgress(1.0);
        } else if (now < ab.counterWindowUntilMs) {
            ab.staggerBar.setTitle("⚡ [카운터 가능!] 지금 카운터 스킬 타격!");
            ab.staggerBar.setColor(BarColor.BLUE);
            ab.staggerBar.setProgress(1.0);
        } else {
            ab.staggerBar.setTitle("◆ 무력화 게이지 (" + (int) Math.round(ab.stagger) + "/" + (int) Math.round(ab.staggerMax) + ")");
            ab.staggerBar.setColor(BarColor.YELLOW);
            ab.staggerBar.setProgress(Math.max(0.0, Math.min(1.0, ab.stagger / Math.max(1.0, ab.staggerMax))));
        }
    }

    public void cleanupBoss(UUID bossId) {
        ActiveBoss ab = activeBosses.remove(bossId);
        if (ab == null) return;
        plugin.getBetterModelBridge().playAnimation(bossId, "death", "die");
        plugin.getBetterModelBridge().detachModel(bossId);
        ab.hpBar.removeAll();
        ab.staggerBar.removeAll();
        if (ab.puppet != null && ab.puppet.isValid()) {
            ab.puppet.remove();
            ab.puppet = null;
        }
        for (Display d : ab.rigParts) {
            if (d != null && d.isValid()) d.remove();
        }
        ab.rigParts.clear();
        if (ab.entity != null && ab.entity.isValid() && !ab.entity.isDead()) {
            ab.entity.remove();
        }
    }

    public void cleanupAll() {
        for (UUID id : new ArrayList<>(activeBosses.keySet())) {
            cleanupBoss(id);
        }
    }

    private void broadcastParty(List<Player> party, Component msg) {
        for (Player p : party) {
            if (p.isOnline()) p.sendMessage(msg);
        }
    }

    private void setAttr(LivingEntity le, Attribute attr, double val) {
        AttributeInstance inst = le.getAttribute(attr);
        if (inst != null) inst.setBaseValue(val);
    }
}
