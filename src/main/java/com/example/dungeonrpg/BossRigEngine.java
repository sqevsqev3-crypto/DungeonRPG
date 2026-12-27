package com.example.dungeonrpg;

import com.example.dungeonrpg.DungeonEnums.Difficulty;
import com.example.dungeonrpg.DungeonEnums.DungeonTier;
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
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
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
 * 사진 4종 모티브 다관절 3D 보스 리그(ItemDisplay + BlockDisplay) & 레이드 기믹 엔진.
 * - T5 스켈레톤 콜로서스: 4.5x 영혼대검 + 왼손 3.0x 영혼구체 + 뼈 갑주
 * - T6 약속된 패왕 라단: 양손 4.2x 흑금 곡선 쌍대검 + 황금 뿔 투구 + 신성 광채
 * - T7 몽환 여제 아브렐슈드: 3.2x 보랏빛 4갈래 뿔 왕관 + 공전하는 초승달 지팡이 2자루
 * - T8 성좌의 창세 천룡: 5.0x 별빛 천룡 두상 + 8마디 파동 유영 별빛 비늘 몸통
 * - 로아/메이플식 가시성 기믹: 적색 경고 장판, 청색 카운터, 무력화 게이지, 4인 쉐어, 동결 구출, 2페이즈 각성
 */
public final class BossRigEngine {

    public static final class ActiveBoss {
        public final LivingEntity entity;
        public final DungeonTier tier;
        public final Difficulty difficulty;
        public final boolean finalBoss;
        public final BossBar hpBar;
        public final BossBar staggerBar;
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
    private final Map<UUID, ActiveBoss> activeBosses = new ConcurrentHashMap<>();

    public BossRigEngine(DungeonRPGPlugin plugin) {
        this.plugin = plugin;
        this.bossTierKey = new NamespacedKey("dungeonrpg", "boss_tier");
    }

    public ActiveBoss getBoss(UUID entityId) {
        return activeBosses.get(entityId);
    }

    public boolean isManagedBoss(Entity e) {
        return e != null && activeBosses.containsKey(e.getUniqueId());
    }

    public ActiveBoss spawnMidBoss(Location loc, DungeonTier tier, Difficulty diff,
                                   double hpScale, double atkScale, List<Player> party) {
        World w = loc.getWorld();
        if (w == null) return null;
        loc.getChunk().load();
        EntityType type = switch (tier) {
            case ANCIENT_GROVE -> EntityType.BOGGED;
            case SUNLIT_TOMB -> EntityType.HUSK;
            case ABYSSAL_SANCTUM -> EntityType.DROWNED;
            case FROSTPEAK_CITADEL -> EntityType.STRAY;
            case SOUL_CATACOMB -> EntityType.WITHER_SKELETON;
            case DIVINITY_GATE -> EntityType.PIGLIN_BRUTE;
            case PHANTOM_CITADEL -> EntityType.WITHER_SKELETON;
            case ASTRAL_SANCTUARY -> EntityType.BREEZE;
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
        double maxHp = tier.baseBossHp * 0.42 * diff.hpMult * hpScale;
        double atk = tier.baseBossAtk * 0.72 * diff.atkMult * atkScale;
        configureBossEntity(le, "중간보스 · " + midTitle, maxHp, atk, 1.65, false, tier);

        BossBar hpBar = Bukkit.createBossBar("⚔ [중간보스] " + midTitle, BarColor.YELLOW, BarStyle.SEGMENTED_10);
        BossBar stagBar = Bukkit.createBossBar("무력화 게이지", BarColor.WHITE, BarStyle.SEGMENTED_6);
        for (Player p : party) {
            hpBar.addPlayer(p);
            stagBar.addPlayer(p);
        }
        ActiveBoss ab = new ActiveBoss(le, tier, diff, false, hpBar, stagBar, tier.baseStaggerMax * 0.6);
        attachMidBossRigParts(ab);
        activeBosses.put(le.getUniqueId(), ab);
        return ab;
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

    public ActiveBoss spawnFinalBoss(Location loc, DungeonTier tier, Difficulty diff,
                                     double hpScale, double atkScale, List<Player> party) {
        World w = loc.getWorld();
        if (w == null) return null;
        loc.getChunk().load();
        w.strikeLightningEffect(loc);
        w.spawnParticle(Particle.END_ROD, loc.clone().add(0, 3.0, 0), 75, 2.2, 3.5, 2.2, 0.18);

        EntityType baseType = switch (tier) {
            case ANCIENT_GROVE -> EntityType.IRON_GOLEM;
            case SUNLIT_TOMB -> EntityType.HUSK;
            case ABYSSAL_SANCTUM -> EntityType.DROWNED;
            case FROSTPEAK_CITADEL -> EntityType.STRAY;
            case SOUL_CATACOMB -> EntityType.WITHER_SKELETON; // T5 스켈레톤 콜로서스
            case DIVINITY_GATE -> EntityType.PIGLIN_BRUTE;    // T6 약속된 황금 패왕 라단
            case PHANTOM_CITADEL -> EntityType.EVOKER;        // T7 몽환 여제 아브렐슈드
            case ASTRAL_SANCTUARY -> EntityType.BREEZE;       // T8 성좌의 창세 천룡 (공중 유영 앵커)
        };

        double scale = switch (tier) {
            case ANCIENT_GROVE -> 1.6;
            case SUNLIT_TOMB, ABYSSAL_SANCTUM -> 1.85;
            case FROSTPEAK_CITADEL -> 2.1;
            case SOUL_CATACOMB -> 2.75;      // 4.5m급 초대형 해골 거신!
            case DIVINITY_GATE -> 2.55;      // 4m급 황금 전신 패왕!
            case PHANTOM_CITADEL -> 2.15;    // 웅장한 부유 여제!
            case ASTRAL_SANCTUARY -> 2.3;    // 천공 천룡 히트박스 앵커!
        };

        LivingEntity le = (LivingEntity) w.spawnEntity(loc, baseType);
        double maxHp = tier.baseBossHp * diff.hpMult * hpScale;
        double atk = tier.baseBossAtk * diff.atkMult * atkScale;
        configureBossEntity(le, tier.bossName, maxHp, atk, scale, true, tier);

        if (tier == DungeonTier.ASTRAL_SANCTUARY) {
            // 천룡 본체는 투명 처리하고 9마디 다관절 ItemDisplay로 완벽히 렌더링!
            le.setInvisible(true);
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
        BossBar stagBar = Bukkit.createBossBar("◆ 무력화 게이지 (파쇄자 1.6x)", BarColor.YELLOW, BarStyle.SEGMENTED_10);
        stagBar.setProgress(0.0);
        for (Player p : party) {
            hpBar.addPlayer(p);
            stagBar.addPlayer(p);
        }

        ActiveBoss ab = new ActiveBoss(le, tier, diff, true, hpBar, stagBar, tier.baseStaggerMax * diff.hpMult * 0.75);
        attachBossRigParts(ab);
        activeBosses.put(le.getUniqueId(), ab);
        return ab;
    }

    private void configureBossEntity(LivingEntity le, String name, double maxHp, double atk,
                                     double scale, boolean finalBoss, DungeonTier tier) {
        le.customName(Component.text(name, tier.color, TextDecoration.BOLD));
        le.setCustomNameVisible(true);
        le.setRemoveWhenFarAway(false);
        le.setPersistent(true);

        setAttr(le, Attribute.MAX_HEALTH, maxHp);
        le.setHealth(maxHp);
        setAttr(le, Attribute.ATTACK_DAMAGE, atk);
        setAttr(le, Attribute.KNOCKBACK_RESISTANCE, finalBoss ? 0.92 : 0.65);
        setAttr(le, Attribute.SCALE, scale);
        setAttr(le, Attribute.MOVEMENT_SPEED, finalBoss ? 0.28 : 0.26);

        // CustomForge 처형인의 심판 등 보스 즉결 처형 면역 태그 + PDC
        le.getPersistentDataContainer().set(bossTierKey, PersistentDataType.STRING,
                (finalBoss ? "FINAL_T" : "MINI_T") + tier.tier);
        le.addScoreboardTag(finalBoss ? "dungeon_boss" : "dungeon_miniboss");

        EntityEquipment eq = le.getEquipment();
        if (eq != null) {
            eq.setHelmetDropChance(0f);
            eq.setChestplateDropChance(0f);
            eq.setLeggingsDropChance(0f);
            eq.setBootsDropChance(0f);
            eq.setItemInMainHandDropChance(0f);
            eq.setItemInOffHandDropChance(0f);
            switch (tier) {
                case SUNLIT_TOMB -> {
                    eq.setHelmet(new ItemStack(Material.GOLDEN_HELMET));
                    eq.setChestplate(new ItemStack(Material.GOLDEN_CHESTPLATE));
                    eq.setItemInMainHand(new ItemStack(Material.GOLDEN_SWORD));
                }
                case ABYSSAL_SANCTUM -> {
                    eq.setHelmet(new ItemStack(Material.TURTLE_HELMET));
                    eq.setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
                    eq.setItemInMainHand(new ItemStack(Material.TRIDENT));
                }
                case FROSTPEAK_CITADEL -> {
                    eq.setHelmet(new ItemStack(Material.DIAMOND_HELMET));
                    eq.setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
                    eq.setItemInMainHand(new ItemStack(Material.DIAMOND_AXE));
                }
                case DIVINITY_GATE -> {
                    eq.setHelmet(new ItemStack(Material.GOLDEN_HELMET));
                    eq.setChestplate(new ItemStack(Material.GOLDEN_CHESTPLATE));
                    eq.setLeggings(new ItemStack(Material.NETHERITE_LEGGINGS));
                    eq.setBoots(new ItemStack(Material.GOLDEN_BOOTS));
                }
                case PHANTOM_CITADEL -> {
                    eq.setChestplate(new ItemStack(Material.NETHERITE_CHESTPLATE));
                    eq.setBoots(new ItemStack(Material.NETHERITE_BOOTS));
                }
                default -> {}
            }
        }
    }

    private void attachBossRigParts(ActiveBoss ab) {
        World w = ab.entity.getWorld();
        Location base = ab.entity.getLocation();
        switch (ab.tier) {
            case SOUL_CATACOMB -> {
                // 사진 2: 스켈레톤 콜로서스 — 0: 거대 영혼대검, 1: 왼손 영혼구체, 2: 흉갑 뼈 블록
                ab.rigParts.add(spawnModelDisplay(w, base, Material.NETHERITE_SWORD, "boss_colossus_sword", 4.6f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.HEART_OF_THE_SEA, "boss_colossus_orb", 3.1f));
                ab.rigParts.add(spawnBlockDisplay(w, base, Material.BONE_BLOCK, 1.9f, 2.2f, 1.2f));
            }
            case DIVINITY_GATE -> {
                // 사진 3: 약속된 패왕 라단 — 0: 우측 곡선 대검, 1: 좌측 곡선 대검, 2: 황금 뿔 투구 & 신성 광채
                ab.rigParts.add(spawnModelDisplay(w, base, Material.GOLDEN_SWORD, "boss_radahn_blade", 4.3f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.GOLDEN_SWORD, "boss_radahn_blade", 4.3f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.GOLDEN_HELMET, "boss_radahn_crown", 3.6f));
            }
            case PHANTOM_CITADEL -> {
                // 사진 1: 몽환 여제 아브렐슈드 — 0: 4갈래 보랏빛 뿔 왕관, 1: 좌측 공전 지팡이, 2: 우측 공전 지팡이
                ab.rigParts.add(spawnModelDisplay(w, base, Material.AMETHYST_SHARD, "boss_brel_crown", 3.4f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.END_ROD, "boss_brel_staff", 3.0f));
                ab.rigParts.add(spawnModelDisplay(w, base, Material.END_ROD, "boss_brel_staff", 3.0f));
            }
            case ASTRAL_SANCTUARY -> {
                // 사진 4: 성좌의 창세 천룡 — 0: 5.0x 별빛 천룡 두상 + 1~8: 8마디 파동 유영 비늘 몸통!
                ab.rigParts.add(spawnModelDisplay(w, base, Material.NETHER_STAR, "boss_dragon_head", 5.0f));
                for (int i = 0; i < 8; i++) {
                    float sz = 4.2f - i * 0.34f;
                    ab.rigParts.add(spawnModelDisplay(w, base, Material.LIGHT_BLUE_DYE, "boss_dragon_scale", sz));
                    ab.dragonTrail.add(base.clone().add(0, 4.0, i * 1.4));
                }
            }
            default -> {}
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

    private BlockDisplay spawnBlockDisplay(World w, Location loc, Material mat, float sx, float sy, float sz) {
        return w.spawn(loc, BlockDisplay.class, d -> {
            d.setBlock(mat.createBlockData());
            d.setBrightness(new Display.Brightness(14, 14));
            d.setTeleportDuration(2);
            d.setTransformation(new Transformation(
                    new Vector3f(-sx / 2f, 0, -sz / 2f),
                    new AxisAngle4f(0, 0, 1, 0),
                    new Vector3f(sx, sy, sz),
                    new AxisAngle4f(0, 0, 1, 0)
            ));
        });
    }

    // =========================================================================
    // 2틱(0.1초)마다 보스 3D 리그 동기화 + 레이드 기믹 실행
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
            updateBossBars(ab, now);
            syncRigAnimation(ab, party, now);

            if (party.isEmpty()) continue;

            // 무력화(그로기) 중이면 이동/패턴 정지
            if (now < ab.groggyUntilMs) {
                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 10, 10, false, false, false));
                if (ab.patternTick % 5 == 0) {
                    le.getWorld().spawnParticle(Particle.CRIT, le.getLocation().add(0, 3.0, 0), 10, 0.8, 0.5, 0.8, 0.05);
                }
                ab.patternTick++;
                continue;
            }

            // 진행 중 기믹(쉐어/메테오/빙결) 체크
            tickOngoingGimmicks(ab, party, now);

            // 2페이즈 각성 체크 (HP 50% 이하, 최종 보스)
            AttributeInstance maxA = le.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxA != null ? maxA.getValue() : 100.0;
            if (ab.finalBoss && !ab.phase2Triggered && le.getHealth() <= maxHp * 0.50) {
                ab.phase2Triggered = true;
                triggerPhase2Awakening(ab, party);
            }

            // 주기적 레이드 패턴 실행
            if (now >= ab.nextPatternMs) {
                long cd = ab.phase2Triggered ? 6_500L : 8_500L;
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
        float yawRad = (float) Math.toRadians(base.getYaw());
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);

        // 중간보스 고유 3D 파츠 애니메이션!
        if (!ab.finalBoss) {
            if (!ab.rigParts.isEmpty()) {
                Display part = ab.rigParts.get(0);
                if (ab.tier == DungeonTier.PHANTOM_CITADEL) {
                    part.teleport(base.clone().add(Math.cos(t) * 0.4, 3.6 + Math.sin(t) * 0.25, Math.sin(t) * 0.4));
                    if (ab.patternTick % 3 == 0) w.spawnParticle(Particle.DRAGON_BREATH, base.clone().add(0, 2.0, 0), 4, 0.8, 0.6, 0.8, 0.01);
                } else if (ab.tier == DungeonTier.ASTRAL_SANCTUARY) {
                    part.teleport(base.clone().add(-fwdX * 0.7, 2.4 + Math.sin(t) * 0.25, -fwdZ * 0.7));
                    if (ab.patternTick % 3 == 0) w.spawnParticle(Particle.END_ROD, base.clone().add(0, 2.2, 0), 4, 0.9, 0.6, 0.9, 0.02);
                } else {
                    part.teleport(base.clone().add(rightX * 1.4 + fwdX * 0.5, 2.3 + Math.sin(t) * 0.25, rightZ * 1.4 + fwdZ * 0.5));
                    if (ab.patternTick % 4 == 0) w.spawnParticle(Particle.FLAME, base.clone().add(0, 1.8, 0), 3, 0.6, 0.5, 0.6, 0.01);
                }
            }
            return;
        }

        switch (ab.tier) {
            case SOUL_CATACOMB -> {
                if (ab.rigParts.size() >= 3) {
                    // 오른손 거대 영혼대검 (주기적 위압 흔들림)
                    double swing = Math.sin(t) * 0.4;
                    ab.rigParts.get(0).teleport(base.clone().add(rightX * 2.2 + fwdX * 0.6, 3.2 + swing, rightZ * 2.2 + fwdZ * 0.6));
                    // 왼손 푸른 영혼구체
                    Location orbLoc = base.clone().add(-rightX * 2.1 + fwdX * 1.1, 3.4 + Math.cos(t * 1.4) * 0.3, -rightZ * 2.1 + fwdZ * 1.1);
                    ab.rigParts.get(1).teleport(orbLoc);
                    if (ab.patternTick % 2 == 0) {
                        w.spawnParticle(Particle.SOUL_FIRE_FLAME, orbLoc, 4, 0.4, 0.4, 0.4, 0.02);
                    }
                    // 뼈 갑주 흉갑
                    ab.rigParts.get(2).teleport(base.clone().add(0, 1.8, 0));
                }
            }
            case DIVINITY_GATE -> {
                if (ab.rigParts.size() >= 3) {
                    // 양손 거대 곡선 쌍대검 (X자 교차 위압 포즈)
                    double lift = Math.sin(t * 1.2) * 0.25;
                    ab.rigParts.get(0).teleport(base.clone().add(rightX * 2.4 + fwdX * 0.7, 2.8 + lift, rightZ * 2.4 + fwdZ * 0.7));
                    ab.rigParts.get(1).teleport(base.clone().add(-rightX * 2.4 + fwdX * 0.7, 2.8 - lift, -rightZ * 2.4 + fwdZ * 0.7));
                    // 머리 위 황금 뿔 투구 & 신성 광채
                    Location crownLoc = base.clone().add(0, 4.9, 0);
                    ab.rigParts.get(2).teleport(crownLoc);
                    if (ab.patternTick % 2 == 0) {
                        w.spawnParticle(Particle.END_ROD, crownLoc, 3, 0.9, 0.5, 0.9, 0.02);
                    }
                }
            }
            case PHANTOM_CITADEL -> {
                if (ab.rigParts.size() >= 3) {
                    // 보랏빛 4갈래 뿔 왕관
                    ab.rigParts.get(0).teleport(base.clone().add(0, 4.3 + Math.sin(t) * 0.15, 0));
                    // 양옆 공전 초승달 지팡이 2자루
                    double orb1X = Math.cos(t * 0.8) * 2.6;
                    double orb1Z = Math.sin(t * 0.8) * 2.6;
                    Location st1 = base.clone().add(orb1X, 3.0 + Math.sin(t * 1.5) * 0.4, orb1Z);
                    Location st2 = base.clone().add(-orb1X, 3.0 - Math.sin(t * 1.5) * 0.4, -orb1Z);
                    ab.rigParts.get(1).teleport(st1);
                    ab.rigParts.get(2).teleport(st2);
                    if (ab.patternTick % 2 == 0) {
                        w.spawnParticle(Particle.DRAGON_BREATH, base.clone().add(0, 2.0, 0), 5, 1.2, 0.9, 1.2, 0.01);
                    }
                }
            }
            case ASTRAL_SANCTUARY -> {
                // 사진 4: 하늘을 S자 파동으로 유영하는 9마디 별빛 천룡!
                if (!ab.rigParts.isEmpty() && !party.isEmpty()) {
                    Player focus = party.get(0);
                    double orbitAng = t * 0.35;
                    double orbitR = 11.0;
                    Location targetHead = focus.getLocation().add(
                            Math.cos(orbitAng) * orbitR,
                            5.2 + Math.sin(t * 0.9) * 1.8,
                            Math.sin(orbitAng) * orbitR
                    );
                    Vector move = targetHead.toVector().subtract(base.toVector());
                    if (move.lengthSquared() > 0.25) {
                        Location next = base.clone().add(move.normalize().multiply(Math.min(1.2, move.length() * 0.25)));
                        le.teleport(next);
                        base = next;
                    }
                    ab.rigParts.get(0).teleport(base.clone().add(0, 1.2, 0));
                    // 몸통 8마디가 머리의 궤적을 S자로 부드럽게 추적!
                    ab.dragonTrail.add(0, base.clone().add(0, 1.2, 0));
                    while (ab.dragonTrail.size() > 36) ab.dragonTrail.remove(ab.dragonTrail.size() - 1);
                    for (int i = 1; i < ab.rigParts.size(); i++) {
                        int idx = Math.min(ab.dragonTrail.size() - 1, i * 3);
                        Location segLoc = ab.dragonTrail.get(idx).clone();
                        segLoc.add(0, Math.sin(t * 1.4 - i * 0.6) * 0.45, 0);
                        ab.rigParts.get(i).teleport(segLoc);
                    }
                    if (ab.patternTick % 2 == 0) {
                        w.spawnParticle(Particle.END_ROD, base.clone().add(0, 1.2, 0), 6, 1.6, 1.2, 1.6, 0.03);
                        w.spawnParticle(Particle.SOUL_FIRE_FLAME, base.clone().add(0, 0.8, 0), 4, 1.2, 0.8, 1.2, 0.02);
                    }
                }
            }
            default -> {}
        }
    }

    private void executeBossPattern(ActiveBoss ab, List<Player> party, long now) {
        LivingEntity boss = ab.entity;
        World w = boss.getWorld();
        Player target = party.get(ThreadLocalRandom.current().nextInt(party.size()));
        int roll = ThreadLocalRandom.current().nextInt(3);

        // 공통 1: 푸른 섬광 카운터 패턴 (2.2초간 파란 빛 → 스킬 적중 시 즉시 무력화 스턴!)
        if (roll == 0 && ab.finalBoss) {
            ab.counterWindowUntilMs = now + 2_200L;
            w.spawnParticle(Particle.SOUL_FIRE_FLAME, boss.getLocation().add(0, 2.2, 0), 45, 1.4, 1.4, 1.4, 0.12);
            for (Player p : party) {
                p.playSound(p.getLocation(), Sound.BLOCK_BELL_RESONATE, 1.0f, 1.6f);
                p.sendActionBar(Component.text("⚡ [푸른 섬광! 카운터 스킬로 지금 타격하세요!]", NamedTextColor.AQUA, TextDecoration.BOLD));
            }
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!boss.isValid() || boss.isDead()) return;
                if (System.currentTimeMillis() < ab.groggyUntilMs) return; // 카운터 성공으로 취소됨
                if (ab.counterWindowUntilMs > 0L) {
                    ab.counterWindowUntilMs = 0L;
                    // 카운터 실패 → 강력한 광역 돌진 충격파
                    dealBossAoe(ab, boss.getLocation(), 9.0, ab.tier.baseBossAtk * ab.difficulty.atkMult * 1.45, party, Particle.EXPLOSION);
                }
            }, 46L);
            return;
        }

        // 티어별 대표 시그니처 기믹!
        if (roll == 1) {
            switch (ab.tier) {
                case FROSTPEAK_CITADEL -> {
                    // T4 눈덩이 동결 구출 기믹!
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
                    // T3 / T6 / T8 4인 쉐어(함께 맞기) 황금 결계!
                    ab.shareTargetId = target.getUniqueId();
                    ab.shareExplodeAtMs = now + 3_500L;
                    broadcastParty(party, Component.text("☀ [협동 쉐어!] ", NamedTextColor.GOLD, TextDecoration.BOLD)
                            .append(Component.text(target.getName() + "님 주변 황금 고리 안에 모두 모이세요! (3.5초)", NamedTextColor.YELLOW)));
                }
                case SOUL_CATACOMB -> {
                    // T5 스켈레톤 콜로서스: 거대 영혼대검 종베기 + 푸른 영혼구체 폭발
                    spawnTelegraphRing(target.getLocation(), 5.5, Color.AQUA, 36);
                    broadcastParty(party, Component.text("☠ [영혼대검 내려찍기!] 바닥 푸른 원 밖으로 피하세요!", NamedTextColor.AQUA, TextDecoration.BOLD));
                    Location impact = target.getLocation().clone();
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!boss.isValid() || boss.isDead()) return;
                        dealBossAoe(ab, impact, 5.5, ab.tier.baseBossAtk * ab.difficulty.atkMult * 1.65, party, Particle.SOUL_FIRE_FLAME);
                    }, 40L);
                }
                case PHANTOM_CITADEL -> {
                    // T7 아브렐슈드: 차원 메테오 + 몽환 장판
                    ab.meteorTarget = target.getLocation().clone();
                    ab.meteorImpactAtMs = now + 3_000L;
                    spawnTelegraphRing(ab.meteorTarget, 6.5, Color.PURPLE, 55);
                    broadcastParty(party, Component.text("✦ [몽환 차원 메테오!] ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)
                            .append(Component.text("보랏빛 원 밖으로 즉시 이탈하세요! (3초)", NamedTextColor.WHITE)));
                }
                default -> {
                    // T1/T2 적색 경고 장판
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

        // 공통 3: 고티어 시그니처 광역기 (T6 라단 중력 끌어당김 / T8 천룡 은하수 브레스 / 일반 3연 장판)
        if (ab.tier == DungeonTier.DIVINITY_GATE) {
            broadcastParty(party, Component.text("⚔ [패왕의 중력 파동!] 끌어당김 직후 이동기로 이탈하세요!", NamedTextColor.GOLD, TextDecoration.BOLD));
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
            // 다중 경고 장판 (모든 파티원 발밑)
            List<Location> spots = new ArrayList<>();
            for (Player p : party) {
                Location l = p.getLocation().clone();
                spots.add(l);
                spawnTelegraphRing(l, 3.8, Color.RED, 38);
            }
            broadcastParty(party, Component.text("⚠ [연쇄 폭격!] 발밑 경고 원을 회피하세요!", NamedTextColor.RED));
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!boss.isValid() || boss.isDead()) return;
                for (Location l : spots) {
                    dealBossAoe(ab, l, 3.8, ab.tier.baseBossAtk * ab.difficulty.atkMult * 1.3, party, Particle.EXPLOSION);
                }
            }, 40L);
        }
    }

    private void tickOngoingGimmicks(ActiveBoss ab, List<Player> party, long now) {
        // 쉐어(함께 맞기) 링 표시 & 폭발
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
                    broadcastParty(party, Component.text("☀ [쉐어 완료] " + count + "명 분담 성공! (인당 피해 " + String.format("%.1f", splitDmg) + ")", NamedTextColor.GOLD));
                }
            }
        }
        // 메테오 착탄
        if (ab.meteorTarget != null && now >= ab.meteorImpactAtMs) {
            Location imp = ab.meteorTarget;
            ab.meteorTarget = null;
            dealBossAoe(ab, imp, 6.5, ab.tier.baseBossAtk * ab.difficulty.atkMult * 1.9, party, Particle.DRAGON_BREATH);
        }
        // 동결 구출 파티클 표시
        for (UUID uid : ab.frozenHitsNeeded.keySet()) {
            Player fp = Bukkit.getPlayer(uid);
            if (fp != null && fp.isOnline()) {
                fp.getWorld().spawnParticle(Particle.SNOWFLAKE, fp.getLocation().add(0, 1.1, 0), 12, 0.5, 0.7, 0.5, 0.01);
            }
        }
    }

    private void triggerPhase2Awakening(ActiveBoss ab, List<Player> party) {
        Location loc = ab.entity.getLocation();
        loc.getWorld().strikeLightningEffect(loc);
        loc.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, loc.clone().add(0, 2.5, 0), 70, 2.5, 2.0, 2.5, 0.25);
        for (Player p : party) {
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.9f, 0.85f);
            p.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.DARK_RED));
            p.sendMessage(Component.text("🔥 [2페이즈 각성!] ", NamedTextColor.RED, TextDecoration.BOLD)
                    .append(Component.text(ab.tier.bossName + "이(가) 진정한 힘을 해방합니다! 패턴 속도 증가!", NamedTextColor.GOLD)));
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
                    rescuer.sendMessage(Component.text("❄ " + victim.getName() + "님의 빙결을 완벽히 깨뜨려 구출했습니다!", NamedTextColor.AQUA));
                    victim.sendMessage(Component.text("❄ " + rescuer.getName() + "님이 당신을 빙결에서 구출했습니다!", NamedTextColor.GREEN));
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
        // 카운터 성공 판정!
        if (canCounter && now < ab.counterWindowUntilMs) {
            ab.counterWindowUntilMs = 0L;
            ab.groggyUntilMs = now + 4_000L;
            ab.entity.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, ab.entity.getLocation().add(0, 2.0, 0), 45, 1.2, 1.2, 1.2, 0.2);
            for (Player p : party) {
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.5f);
            }
            broadcastParty(party, Component.text("⚡ [카운터 성공!!] ", NamedTextColor.AQUA, TextDecoration.BOLD)
                    .append(Component.text(attacker.getName() + "님이 보스 패턴을 차단했습니다! (4초 스턴 · 피해 +25%)", NamedTextColor.GOLD)));
            return true;
        }
        // 무력화 게이지 누적
        if (now >= ab.groggyUntilMs) {
            ab.stagger += staggerAmt;
            if (ab.stagger >= ab.staggerMax) {
                ab.stagger = 0.0;
                ab.groggyUntilMs = now + 5_000L;
                ab.entity.getWorld().spawnParticle(Particle.EXPLOSION, ab.entity.getLocation().add(0, 2.0, 0), 3, 1.0, 0.8, 1.0, 0.05);
                for (Player p : party) {
                    p.playSound(p.getLocation(), Sound.ENTITY_IRON_GOLEM_DEATH, 0.9f, 0.7f);
                }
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
        Particle.DustOptions dust = new Particle.DustOptions(color, 1.5f);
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
        double hpPct = Math.max(0.0, Math.min(1.0, ab.entity.getHealth() / maxHp));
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
        ab.hpBar.removeAll();
        ab.staggerBar.removeAll();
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
