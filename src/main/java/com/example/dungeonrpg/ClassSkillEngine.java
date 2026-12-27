package com.example.dungeonrpg;

import com.example.dungeonrpg.DungeonEnums.MidBossBuff;
import com.example.dungeonrpg.DungeonEnums.RpgClass;
import com.example.dungeonrpg.DungeonEnums.SkillDef;
import com.example.dungeonrpg.DungeonEnums.StatType;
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
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 던전 RPG 전투 & 3D 시네마틱 스킬 엔진 (v1.1 대폭 상향!).
 * - 평타: 3D 곡선 검기 아크 + 홀로그램 데미지 팝업 + 3타 X자 피니셔 폭발!
 * - 핫바 2~5번 & 9번: 64x64 커스텀 리소스팩 RPG 스킬 버튼 아이콘 적용!
 * - 2번 이동기: 8틱 잔상 대시/순간이동 + 출/도착 충격파 링 + 경로 슬래시!
 * - 3번 스킬: 실제 3D 거대 검기/화염구/창파(ItemDisplay 3.5x) 고속 비행 + 낙뢰 연쇄 폭발!
 * - 4번 스킬: 4연속 다단 난무/폭격 + 회전 검풍 기둥 (4회 연속 데미지 팝업!)
 * - 5번 궁극기: 2중 회전 마법진 전개 + 하늘 20칸 위에서 3D 초대형 천검/운석 5자루 수직 낙하 대폭발!
 */
public final class ClassSkillEngine {

    private final DungeonRPGPlugin plugin;
    private final NamespacedKey skillTagKey;
    private final NamespacedKey elixirKey;
    private final Map<UUID, Map<Integer, Long>> cooldowns = new HashMap<>();
    private final Map<UUID, Long> elixirCooldowns = new HashMap<>();
    private final Map<UUID, Long> partyAtkBuffUntil = new HashMap<>();
    private final Map<UUID, Integer> basicComboCount = new HashMap<>();
    private final java.util.Set<UUID> activeSkillDamage = new java.util.HashSet<>();

    public boolean isApplyingSkillDamage(UUID attackerId) {
        return activeSkillDamage.contains(attackerId);
    }

    public ClassSkillEngine(DungeonRPGPlugin plugin) {
        this.plugin = plugin;
        this.skillTagKey = new NamespacedKey(plugin, "dungeon_skill_slot");
        this.elixirKey = new NamespacedKey(plugin, "dungeon_elixir");
    }

    public ItemStack createElixir(int amount) {
        ItemStack stack = new ItemStack(Material.HONEY_BOTTLE, Math.max(1, amount));
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("✦ 던전 즉시 회복 엘릭서", NamedTextColor.RED, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("던전 9번 슬롯에서 즉시 회복!", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                    Component.text("효과: 최대 체력 55% 회복 + 디버프 정화", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false),
                    Component.text("쿨타임: " + plugin.getElixirCooldownSec() + "초", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
            ));
            meta.setItemModel(new NamespacedKey("customforge", "skill_elixir"));
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(elixirKey, PersistentDataType.BYTE, (byte) 1);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public boolean isElixir(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(elixirKey, PersistentDataType.BYTE);
    }

    public boolean isSkillHotbarIcon(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(skillTagKey, PersistentDataType.INTEGER);
    }

    public void equipDungeonHotbar(Player player, ItemStack weapon, RpgClass rpgClass, int enhanceLevel, int elixirCount) {
        for (int i = 0; i < 9; i++) {
            player.getInventory().setItem(i, null);
        }
        player.getInventory().setItem(0, weapon.clone());
        for (int slot = 1; slot <= 4; slot++) {
            SkillDef skill = rpgClass.skillForHotbarSlot(slot);
            int req = rpgClass.requiredEnhanceForSlot(slot);
            boolean unlocked = enhanceLevel >= req;
            ItemStack icon = new ItemStack(unlocked ? skill.icon() : Material.GRAY_DYE);
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.displayName(Component.text(
                        "[" + (slot + 1) + "] " + skill.name() + (unlocked ? "" : " (잠김 +" + req + ")"),
                        unlocked ? rpgClass.color : NamedTextColor.DARK_GRAY, TextDecoration.BOLD
                ).decoration(TextDecoration.ITALIC, false));
                List<Component> lore = new ArrayList<>();
                lore.add(Component.text(skill.desc(), NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
                lore.add(Component.text("쿨타임: " + skill.cooldownSec() + "초" + (skill.canCounter() ? " · ⚡카운터 가능" : ""),
                        NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
                if (!unlocked) {
                    lore.add(Component.text("장비 +" + req + "강 이상 달성 시 해금!", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(lore);
                meta.setItemModel(new NamespacedKey("customforge", unlocked ? skill.skillModelId() : "skill_locked"));
                if (unlocked) meta.setEnchantmentGlintOverride(true);
                meta.getPersistentDataContainer().set(skillTagKey, PersistentDataType.INTEGER, slot);
                icon.setItemMeta(meta);
            }
            player.getInventory().setItem(slot, icon);
        }
        if (elixirCount > 0) {
            player.getInventory().setItem(8, createElixir(elixirCount));
        }
        player.getInventory().setHeldItemSlot(0);
    }

    // =========================================================================
    // 찰진 평타 3D 검기 아크 + 3타 X자 피니셔 + 홀로그램 데미지 팝업!
    // =========================================================================
    public double handleJuicyBasicHit(Player attacker, LivingEntity victim, double baseDamage,
                                      RpgClass cls, DungeonSessionManager.DungeonInstance inst) {
        int combo = basicComboCount.merge(attacker.getUniqueId(), 1, Integer::sum);
        boolean finisher = (combo % 3 == 0);
        Color slashCol = classColor(cls);
        Location center = victim.getLocation().add(0, 1.15, 0);
        Vector fwd = attacker.getEyeLocation().getDirection().normalize();

        // 1) 매 평타마다 3D 곡선 검기 아크! (1타 우→좌, 2타 좌→우, 3타 초대형 X자 피니셔!)
        double tilt = (combo % 3 == 1) ? 0.35 : ((combo % 3 == 2) ? -0.35 : 0.65);
        spawnSlashArc(attacker.getLocation().add(0, 1.15, 0), fwd, 3.0, tilt, slashCol, 1.4f);
        victim.getWorld().spawnParticle(Particle.SWEEP_ATTACK, center, 2, 0.3, 0.2, 0.3, 0.0);
        victim.getWorld().spawnParticle(Particle.CRIT, center, 8, 0.35, 0.35, 0.35, 0.15);

        double finalDmg = baseDamage;
        if (finisher) {
            // 3타 피니셔: 반대 대각선 X자 검기 + 충격파 링 + 보너스 피해 +35%!
            spawnSlashArc(attacker.getLocation().add(0, 1.15, 0), fwd, 3.8, -0.65, Color.WHITE, 1.8f);
            drawGroundRing(victim.getLocation(), 3.2, slashCol, 1.4f);
            victim.getWorld().spawnParticle(Particle.FLAME, center, 16, 0.6, 0.4, 0.6, 0.08);
            attacker.playSound(center, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.0f, 1.25f);
            finalDmg *= 1.35;
            if (cls == RpgClass.TIDAL_ORACLE) {
                healParty(attacker, inst.onlineParty(), 0.08, 10.0, Particle.HEART);
            }
        }
        spawnDamagePopup(center, finalDmg, finisher);
        return finalDmg;
    }

    public boolean tryUseElixir(Player player, DungeonSessionManager.DungeonInstance inst) {
        long now = System.currentTimeMillis();
        long cdEnd = elixirCooldowns.getOrDefault(player.getUniqueId(), 0L);
        if (now < cdEnd) {
            long rem = Math.max(1L, (cdEnd - now + 999L) / 1000L);
            player.sendActionBar(Component.text("[엘릭서] 쿨타임 " + rem + "초 남음", NamedTextColor.RED));
            return false;
        }
        ItemStack slot9 = player.getInventory().getItem(8);
        if (!isElixir(slot9)) {
            player.sendActionBar(Component.text("[엘릭서] 보유한 엘릭서가 없습니다!", NamedTextColor.RED));
            return false;
        }
        if (slot9.getAmount() <= 1) player.getInventory().setItem(8, null);
        else slot9.setAmount(slot9.getAmount() - 1);

        elixirCooldowns.put(player.getUniqueId(), now + plugin.getElixirCooldownSec() * 1000L);
        AttributeInstance maxA = player.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxA != null ? maxA.getValue() : 20.0;
        double heal = maxHp * plugin.getElixirHealRatio();
        player.setHealth(Math.min(maxHp, player.getHealth() + heal));
        player.removePotionEffect(PotionEffectType.WITHER);
        player.removePotionEffect(PotionEffectType.POISON);
        player.removePotionEffect(PotionEffectType.SLOWNESS);
        drawGroundRing(player.getLocation(), 2.5, Color.LIME, 1.5f);
        player.getWorld().spawnParticle(Particle.HEART, player.getLocation().add(0, 1.4, 0), 18, 0.6, 0.5, 0.6, 0.06);
        player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_DRINK, 1.0f, 1.3f);
        player.sendActionBar(Component.text("✦ [엘릭서!] 체력 +" + String.format("%.1f", heal) + " 회복!", NamedTextColor.GREEN, TextDecoration.BOLD));
        inst.recordElixirUsed(player.getUniqueId());
        return true;
    }

    public void triggerSkillSlot(Player player, int hotbarSlot, DungeonSessionManager.DungeonInstance inst) {
        DungeonSessionManager.ParticipantState ps = inst.participants.get(player.getUniqueId());
        if (ps == null) return;
        RpgClass cls = ps.rpgClass;
        SkillDef skill = cls.skillForHotbarSlot(hotbarSlot);
        if (skill == null) return;

        int req = cls.requiredEnhanceForSlot(hotbarSlot);
        if (ps.enhanceLevel < req) {
            player.sendActionBar(Component.text("[" + skill.name() + "] 장비 +" + req + "강 이상부터 해금!", NamedTextColor.RED));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 1.0f);
            return;
        }

        long now = System.currentTimeMillis();
        Map<Integer, Long> pCd = cooldowns.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>());
        long endMs = pCd.getOrDefault(hotbarSlot, 0L);
        if (now < endMs) {
            long rem = Math.max(1L, (endMs - now + 999L) / 1000L);
            player.sendActionBar(Component.text("[" + skill.name() + "] 쿨타임 " + rem + "초 남음", NamedTextColor.GRAY));
            return;
        }

        int hastePts = plugin.getPlayerStat(player.getUniqueId(), StatType.HASTE);
        double cdr = Math.min(0.45, hastePts * 0.02 + (ps.midBuff == MidBossBuff.TEMPEST ? 0.25 : 0.0));
        long actualCdMs = Math.max(2_000L, Math.round(skill.cooldownSec() * 1000.0 * (1.0 - cdr)));
        pCd.put(hotbarSlot, now + actualCdMs);

        int strPts = plugin.getPlayerStat(player.getUniqueId(), StatType.STR);
        int agiPts = plugin.getPlayerStat(player.getUniqueId(), StatType.AGI);
        double basePower = (15.0 + ps.enhanceLevel * 4.2) * cls.dmgMult * skill.damageScale();
        basePower *= (1.0 + strPts * 0.03);
        if (ps.midBuff == MidBossBuff.ONSLAUGHT) basePower *= 1.22;
        if (now < partyAtkBuffUntil.getOrDefault(player.getUniqueId(), 0L)) basePower *= 1.20;

        double critChance = 0.18 + agiPts * 0.015 + (cls == RpgClass.ARCHER ? 0.15 : 0.0);
        boolean crit = ThreadLocalRandom.current().nextDouble() < critChance;
        if (crit) basePower *= 1.40;
        double staggerPower = skill.staggerPower() * cls.staggerMult;

        executeCinematicSkill(player, cls, hotbarSlot, skill, basePower, staggerPower, crit, inst);
    }

    private void executeCinematicSkill(Player player, RpgClass cls, int slot, SkillDef skill,
                                       double damage, double stagger, boolean crit,
                                       DungeonSessionManager.DungeonInstance inst) {
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        World w = player.getWorld();
        Color col = classColor(cls);
        List<Player> party = inst.onlineParty();

        // ---------------------------------------------------------------------
        // [2번] 고속 이동기 — 출발 폭발 링 + 8틱 연속 잔상 트레일 + 도착 충격파 + 경로 일섬!
        // ---------------------------------------------------------------------
        if (slot == 1) {
            Location startLoc = player.getLocation().clone();
            drawGroundRing(startLoc, 3.0, col, 1.6f);
            w.spawnParticle(Particle.EXPLOSION, startLoc.clone().add(0, 0.8, 0), 1, 0.2, 0.2, 0.2, 0.0);

            if (cls == RpgClass.ARCHER) {
                player.setVelocity(dir.clone().multiply(-1.55).setY(0.48));
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 70, 1, true, false, true));
                spawnSlashArc(startLoc.clone().add(0, 1.2, 0), dir, 4.2, 0.0, col, 1.8f);
                hitLineEnemies(player, eye, dir, 10.0, 3.0, damage, stagger, skill.canCounter(), crit, inst, col);
            } else if (cls == RpgClass.MAGE || cls == RpgClass.REAPER) {
                Location dest = findSafeBlink(player, 9.5);
                drawLineBeam(startLoc.clone().add(0, 1.1, 0), dest.clone().add(0, 1.1, 0), col, 1.8f);
                player.teleport(dest);
                drawGroundRing(dest, 4.2, col, 1.8f);
                spawnSlashArc(dest.clone().add(0, 1.2, 0), dir, 4.5, 0.4, Color.WHITE, 1.8f);
                w.spawnParticle(Particle.END_ROD, dest.clone().add(0, 1.0, 0), 30, 1.2, 0.8, 1.2, 0.12);
                hitNearbyEnemies(player, dest, 5.0, damage, stagger, skill.canCounter(), crit, inst);
            } else {
                Vector dash = dir.clone().setY(0.18).normalize().multiply(1.75);
                player.setVelocity(dash);
                spawnSlashArc(startLoc.clone().add(0, 1.2, 0), dir, 4.5, 0.2, col, 1.8f);
                // 8틱 동안 잔상 & 도착 충격파
                for (int t = 1; t <= 8; t++) {
                    int step = t;
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!player.isOnline()) return;
                        Location cur = player.getLocation();
                        cur.getWorld().spawnParticle(Particle.DUST, cur.clone().add(0, 1.0, 0), 10, 0.35, 0.5, 0.35, 0,
                                new Particle.DustOptions(col, 1.7f));
                        cur.getWorld().spawnParticle(Particle.END_ROD, cur.clone().add(0, 0.9, 0), 3, 0.25, 0.3, 0.25, 0.02);
                        if (step == 8) {
                            drawGroundRing(cur, 4.0, col, 1.7f);
                            spawnSlashArc(cur.clone().add(0, 1.2, 0), dir, 4.2, -0.35, Color.WHITE, 1.7f);
                            hitNearbyEnemies(player, cur, 4.8, damage * 0.65, stagger * 0.5, skill.canCounter(), crit, inst);
                        }
                    }, t);
                }
                hitLineEnemies(player, eye, dir, 8.0, 3.0, damage * 0.7, stagger * 0.6, skill.canCounter(), crit, inst, col);
            }
            if (cls == RpgClass.TIDAL_ORACLE) {
                for (Player ally : party) ally.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 90, 1, true, false, true));
            }
            w.playSound(startLoc, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1.0f, 1.35f);
            player.sendActionBar(Component.text("⚡ [" + skill.name() + "] 잔상 일섬!", cls.color, TextDecoration.BOLD));
            return;
        }

        // ---------------------------------------------------------------------
        // [3번] 기본 스킬 1 — 기존 궁극기급! 실제 3D 거대 투사체/검기(ItemDisplay 3.5x) 고속 비행 + 낙뢰 폭발!
        // ---------------------------------------------------------------------
        if (slot == 2) {
            if (cls == RpgClass.TIDAL_ORACLE) {
                healParty(player, party, 0.35, 14.0, Particle.HEART);
                drawGroundRing(player.getLocation(), 7.0, Color.AQUA, 2.0f);
                w.spawnParticle(Particle.END_ROD, player.getLocation().add(0, 1.5, 0), 50, 3.0, 1.0, 3.0, 0.12);
                hitNearbyEnemies(player, player.getLocation(), 7.0, damage, stagger, skill.canCounter(), crit, inst);
                player.sendActionBar(Component.text("✦ [" + skill.name() + "] 치유 해일 폭발!", NamedTextColor.AQUA, TextDecoration.BOLD));
                return;
            }
            // 실제 3D 거대 검기/무기 투사체 비행!
            Location launch = eye.clone().add(dir.clone().multiply(1.5));
            Material projMat = switch (cls) {
                case LANCER -> Material.TRIDENT;
                case MAGE -> Material.FIRE_CHARGE;
                case ARCHER -> Material.SPECTRAL_ARROW;
                case REAPER -> Material.NETHERITE_HOE;
                case BREAKER, CRUSHER -> Material.MACE;
                default -> Material.DIAMOND_SWORD;
            };
            ItemDisplay wave = w.spawn(launch, ItemDisplay.class, d -> {
                d.setItemStack(new ItemStack(projMat));
                d.setBrightness(new Display.Brightness(15, 15));
                d.setTeleportDuration(1);
                d.setTransformation(new Transformation(
                        new Vector3f(0, 0, 0),
                        new AxisAngle4f((float) Math.toRadians(90), 1, 0, 0),
                        new Vector3f(3.6f, 3.6f, 3.6f),
                        new AxisAngle4f(0, 0, 1, 0)
                ));
            });

            spawnSlashArc(player.getLocation().add(0, 1.2, 0), dir, 5.2, 0.0, col, 2.0f);
            w.playSound(launch, Sound.ENTITY_WITHER_SHOOT, 0.8f, 1.2f);

            for (int step = 1; step <= 10; step++) {
                int s = step;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    Location pos = launch.clone().add(dir.clone().multiply(s * 1.5));
                    if (wave.isValid()) wave.teleport(pos);
                    w.spawnParticle(Particle.DUST, pos, 18, 0.8, 0.5, 0.8, 0, new Particle.DustOptions(col, 2.0f));
                    w.spawnParticle(Particle.END_ROD, pos, 6, 0.6, 0.4, 0.6, 0.04);
                    w.spawnParticle(Particle.SWEEP_ATTACK, pos, 2, 0.5, 0.3, 0.5, 0.0);
                    if (s == 5 || s == 10) {
                        w.strikeLightningEffect(pos);
                        w.spawnParticle(Particle.EXPLOSION, pos, 2, 0.6, 0.4, 0.6, 0.02);
                        drawGroundRing(pos.clone().subtract(0, 1.0, 0), 4.2, col, 1.8f);
                    }
                    if (s == 10 && wave.isValid()) wave.remove();
                }, step);
            }
            hitLineEnemies(player, eye, dir, 15.5, 3.5, damage, stagger, skill.canCounter(), crit, inst, col);
            player.sendActionBar(Component.text("🔥 [" + skill.name() + "] 파동 발사!", cls.color, TextDecoration.BOLD));
            return;
        }

        // ---------------------------------------------------------------------
        // [4번] 기본 스킬 2 — 4연속 다단 난무/폭풍 (실제 4회 연속 타격 + 회오리 기둥!)
        // ---------------------------------------------------------------------
        if (slot == 3) {
            if (cls == RpgClass.BERSERKER) {
                long until = System.currentTimeMillis() + 8_000L;
                for (Player ally : party) {
                    partyAtkBuffUntil.put(ally.getUniqueId(), until);
                    ally.sendActionBar(Component.text("🔥 [전장의 포효!] 8초간 공격력 +20%!", NamedTextColor.RED, TextDecoration.BOLD));
                }
            } else if (cls == RpgClass.BREAKER || cls == RpgClass.CRUSHER || cls == RpgClass.TIDAL_ORACLE) {
                for (Player ally : party) {
                    ally.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 160, 1, true, false, true));
                    ally.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 120, 0, true, false, true));
                    drawGroundRing(ally.getLocation(), 2.4, Color.YELLOW, 1.6f);
                }
            }

            Location center = (cls == RpgClass.ARCHER || cls == RpgClass.MAGE)
                    ? player.getLocation().add(dir.clone().multiply(7.0))
                    : player.getLocation();

            for (int hitIdx = 0; hitIdx < 4; hitIdx++) {
                int h = hitIdx;
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!player.isOnline()) return;
                    Location curCenter = (cls == RpgClass.ARCHER || cls == RpgClass.MAGE) ? center : player.getLocation();
                    double tilt = (h % 2 == 0) ? 0.55 : -0.55;
                    spawnSlashArc(curCenter.clone().add(0, 1.3 + h * 0.25, 0), dir, 5.2, tilt, h == 3 ? Color.WHITE : col, 2.0f);
                    // 상승하는 검풍/원소 회오리 기둥!
                    for (int a = 0; a < 360; a += 24) {
                        double rad = Math.toRadians(a + h * 30);
                        double radLen = 2.0 + h * 1.1;
                        w.spawnParticle(Particle.DUST,
                                curCenter.getX() + Math.cos(rad) * radLen,
                                curCenter.getY() + 0.5 + h * 0.9,
                                curCenter.getZ() + Math.sin(rad) * radLen,
                                1, 0, 0, 0, 0, new Particle.DustOptions(col, 1.9f));
                    }
                    w.spawnParticle(Particle.SWEEP_ATTACK, curCenter.clone().add(0, 1.2, 0), 6, 2.2, 0.6, 2.2, 0.0);
                    w.playSound(curCenter, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.9f, 1.0f + h * 0.15f);
                    if (h == 3) {
                        w.strikeLightningEffect(curCenter);
                        drawGroundRing(curCenter, 6.2, Color.WHITE, 2.0f);
                    }
                    hitNearbyEnemies(player, curCenter, 6.5, damage * 0.30, stagger * 0.28, skill.canCounter(), crit, inst);
                }, hitIdx * 4L);
            }
            player.sendActionBar(Component.text("🌪 [" + skill.name() + "] 4연속 난무!", cls.color, TextDecoration.BOLD));
            return;
        }

        // ---------------------------------------------------------------------
        // [5번] 초월 궁극기 (+8 해금!) — 2중 거대 마법진 전개 + 하늘 20칸에서 3D 초대형 천검/운석 5자루 낙하 폭격!
        // ---------------------------------------------------------------------
        if (slot == 4) {
            if (cls == RpgClass.TIDAL_ORACLE) {
                healParty(player, party, 0.70, 24.0, Particle.END_ROD);
            }
            Location impactCenter = player.getLocation().add(dir.clone().multiply(7.0));

            // 1단계: 바닥에 거대 2중 회전 마법진 전개!
            drawGroundRing(impactCenter, 8.8, col, 2.2f);
            drawGroundRing(impactCenter, 5.2, Color.WHITE, 2.0f);
            for (Player ally : party) {
                ally.sendActionBar(Component.text("★ " + player.getName() + "의 초월 궁극기 [" + skill.name() + "] 발동!! ★",
                        cls.color, TextDecoration.BOLD));
                ally.playSound(ally.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 1.4f);
            }

            // 2단계: 하늘 20칸 위에서 3D 초대형 무기/운석 5자루가 0.15초 간격으로 수직 강하해 지면에 꽂힘!
            Material skyMat = switch (cls) {
                case LANCER -> Material.TRIDENT;
                case BERSERKER -> Material.NETHERITE_AXE;
                case ARCHER -> Material.END_ROD;
                case BREAKER, CRUSHER -> Material.MACE;
                case MAGE -> Material.MAGMA_BLOCK;
                case REAPER -> Material.NETHERITE_HOE;
                case TIDAL_ORACLE -> Material.CONDUIT;
                default -> Material.GOLDEN_SWORD;
            };
            double[][] offsets = {{0, 0}, {3.8, 2.2}, {-3.8, 2.2}, {3.2, -3.2}, {-3.2, -3.2}};
            for (int k = 0; k < offsets.length; k++) {
                int idx = k;
                double ox = offsets[k][0], oz = offsets[k][1];
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    Location ground = impactCenter.clone().add(ox, 0.2, oz);
                    Location skyStart = ground.clone().add(0, 18.0, 0);
                    float scale = (idx == 0) ? 7.2f : 5.0f;

                    ItemDisplay giant = w.spawn(skyStart, ItemDisplay.class, d -> {
                        d.setItemStack(new ItemStack(skyMat));
                        d.setBrightness(new Display.Brightness(15, 15));
                        d.setTeleportDuration(4);
                        d.setTransformation(new Transformation(
                                new Vector3f(0, 0, 0),
                                new AxisAngle4f((float) Math.toRadians(135), 0, 0, 1),
                                new Vector3f(scale, scale, scale),
                                new AxisAngle4f(0, 0, 1, 0)
                        ));
                    });

                    // 2틱 뒤 고속 낙하!
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (giant.isValid()) giant.teleport(ground.clone().add(0, 1.5, 0));
                    }, 2L);

                    // 6틱 뒤 지면 착탄 대폭발!
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        w.strikeLightningEffect(ground);
                        w.spawnParticle(Particle.EXPLOSION_EMITTER, ground.clone().add(0, 1.0, 0), 1, 0.3, 0.3, 0.3, 0.0);
                        w.spawnParticle(Particle.END_ROD, ground.clone().add(0, 2.0, 0), 45, 2.4, 2.2, 2.4, 0.18);
                        w.spawnParticle(Particle.FLAME, ground.clone().add(0, 1.0, 0), 35, 2.0, 1.0, 2.0, 0.12);
                        drawGroundRing(ground, idx == 0 ? 9.0 : 4.5, idx == 0 ? Color.YELLOW : col, 2.2f);
                        w.playSound(ground, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, idx == 0 ? 0.7f : 1.0f);
                        hitNearbyEnemies(player, ground, idx == 0 ? 9.5 : 5.5,
                                damage * (idx == 0 ? 0.36 : 0.18), stagger * 0.24, skill.canCounter(), crit, inst);
                    }, 6L);

                    // 지면에 1.4초간 꽂혀 있다가 소멸!
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (giant.isValid()) giant.remove();
                    }, 34L);
                }, k * 3L);
            }
        }
    }

    // =========================================================================
    // 시각 연출 프리미티브 (3D 검기 아크 · 빔 · 마법진 링 · 홀로그램 데미지 팝업)
    // =========================================================================
    private void spawnSlashArc(Location origin, Vector forward, double radius, double tiltAngle, Color color, float size) {
        World w = origin.getWorld();
        if (w == null) return;
        Vector fwd = forward.clone().setY(0);
        if (fwd.lengthSquared() < 0.001) fwd = new Vector(0, 0, 1);
        fwd.normalize();
        Vector right = new Vector(-fwd.getZ(), 0, fwd.getX()).normalize();
        Particle.DustOptions dust = new Particle.DustOptions(color, size);

        for (int deg = -68; deg <= 68; deg += 8) {
            double rad = Math.toRadians(deg);
            double fx = Math.cos(rad) * radius;
            double rx = Math.sin(rad) * radius;
            double dy = Math.sin(rad) * Math.sin(tiltAngle) * 1.5;
            Location pt = origin.clone()
                    .add(fwd.clone().multiply(fx))
                    .add(right.clone().multiply(rx))
                    .add(0, dy, 0);
            w.spawnParticle(Particle.DUST, pt, 1, 0, 0, 0, 0, dust);
        }
    }

    private void drawGroundRing(Location center, double radius, Color color, float size) {
        World w = center.getWorld();
        if (w == null) return;
        Particle.DustOptions dust = new Particle.DustOptions(color, size);
        for (int a = 0; a < 360; a += 12) {
            double rad = Math.toRadians(a);
            w.spawnParticle(Particle.DUST,
                    center.getX() + Math.cos(rad) * radius,
                    center.getY() + 0.2,
                    center.getZ() + Math.sin(rad) * radius,
                    1, 0, 0, 0, 0, dust);
        }
    }

    private void drawLineBeam(Location from, Location to, Color color, float size) {
        World w = from.getWorld();
        if (w == null) return;
        Vector diff = to.toVector().subtract(from.toVector());
        double len = diff.length();
        if (len < 0.1) return;
        Vector step = diff.normalize().multiply(0.5);
        Particle.DustOptions dust = new Particle.DustOptions(color, size);
        Location cur = from.clone();
        for (double d = 0; d < len; d += 0.5) {
            w.spawnParticle(Particle.DUST, cur, 1, 0, 0, 0, 0, dust);
            cur.add(step);
        }
    }

    public void showPopup(Location loc, double dmg, boolean crit) {
        spawnDamagePopup(loc, dmg, crit);
    }

    private void spawnDamagePopup(Location loc, double dmg, boolean crit) {
        World w = loc.getWorld();
        if (w == null) return;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        Location spawnLoc = loc.clone().add(rng.nextDouble(-0.7, 0.7), rng.nextDouble(0.4, 1.1), rng.nextDouble(-0.7, 0.7));
        TextDisplay td = w.spawn(spawnLoc, TextDisplay.class, d -> {
            d.text(crit
                    ? Component.text("⚡ " + String.format("%.0f!", dmg), NamedTextColor.GOLD, TextDecoration.BOLD)
                    : Component.text("✦ " + String.format("%.0f", dmg), NamedTextColor.WHITE, TextDecoration.BOLD));
            d.setBillboard(Display.Billboard.CENTER);
            d.setSeeThrough(true);
            d.setShadowed(true);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTeleportDuration(8);
        });
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (td.isValid()) td.teleport(spawnLoc.clone().add(0, 0.75, 0));
        }, 1L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (td.isValid()) td.remove();
        }, 13L);
    }

    private Color classColor(RpgClass cls) {
        return switch (cls) {
            case BLADEMASTER -> Color.fromRGB(90, 230, 255);
            case LANCER -> Color.fromRGB(40, 180, 255);
            case BERSERKER -> Color.fromRGB(255, 65, 45);
            case ARCHER -> Color.fromRGB(110, 255, 130);
            case BREAKER, CRUSHER -> Color.fromRGB(255, 195, 50);
            case MAGE -> Color.fromRGB(215, 95, 255);
            case REAPER -> Color.fromRGB(165, 55, 235);
            case TIDAL_ORACLE -> Color.fromRGB(60, 240, 225);
        };
    }

    private void hitLineEnemies(Player attacker, Location origin, Vector dir, double length, double width,
                                double dmg, double stagger, boolean canCounter, boolean crit,
                                DungeonSessionManager.DungeonInstance inst, Color col) {
        List<LivingEntity> hit = new ArrayList<>();
        for (Entity e : attacker.getNearbyEntities(length + 2, 5.0, length + 2)) {
            if (!(e instanceof LivingEntity le) || le instanceof Player) continue;
            if (!isDungeonTarget(le)) continue;
            Vector to = le.getLocation().add(0, 1.0, 0).toVector().subtract(origin.toVector());
            double proj = to.dot(dir);
            if (proj < 0 || proj > length) continue;
            double perpSq = to.lengthSquared() - proj * proj;
            if (perpSq <= width * width) hit.add(le);
        }
        applySkillHits(attacker, hit, dmg, stagger, canCounter, crit, inst);
    }

    private void hitNearbyEnemies(Player attacker, Location center, double radius,
                                  double dmg, double stagger, boolean canCounter, boolean crit,
                                  DungeonSessionManager.DungeonInstance inst) {
        World w = center.getWorld();
        if (w == null) return;
        List<LivingEntity> hit = new ArrayList<>();
        for (Entity e : w.getNearbyEntities(center, radius, 6.0, radius)) {
            if (e instanceof LivingEntity le && !(le instanceof Player) && isDungeonTarget(le)) {
                hit.add(le);
            }
        }
        applySkillHits(attacker, hit, dmg, stagger, canCounter, crit, inst);
    }

    private void applySkillHits(Player attacker, List<LivingEntity> targets, double dmg, double stagger,
                                boolean canCounter, boolean crit, DungeonSessionManager.DungeonInstance inst) {
        BossRigEngine rig = plugin.getBossRigEngine();
        for (LivingEntity le : targets) {
            BossRigEngine.ActiveBoss ab = rig.getBoss(le.getUniqueId());
            double finalDmg = dmg;
            if (ab != null) {
                if (rig.isGroggy(ab)) finalDmg *= 1.25;
                rig.applyStaggerAndCounter(ab, attacker, stagger, canCounter, inst.onlineParty());
            }
            try {
                activeSkillDamage.add(attacker.getUniqueId());
                le.damage(finalDmg, attacker);
            } finally {
                activeSkillDamage.remove(attacker.getUniqueId());
            }
            inst.recordDamage(attacker.getUniqueId(), finalDmg);
            spawnDamagePopup(le.getLocation().add(0, 1.4, 0), finalDmg, crit);
            if (crit) {
                le.getWorld().spawnParticle(Particle.CRIT, le.getLocation().add(0, 1.2, 0), 12, 0.4, 0.4, 0.4, 0.12);
            }
        }
    }

    private void healParty(Player caster, List<Player> party, double ratio, double radius, Particle p) {
        double r2 = radius * radius;
        for (Player ally : party) {
            if (!ally.isOnline() || !ally.getWorld().equals(caster.getWorld())) continue;
            if (ally.getLocation().distanceSquared(caster.getLocation()) > r2) continue;
            AttributeInstance maxA = ally.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxA != null ? maxA.getValue() : 20.0;
            ally.setHealth(Math.min(maxHp, ally.getHealth() + maxHp * ratio));
            ally.getWorld().spawnParticle(p, ally.getLocation().add(0, 1.4, 0), 14, 0.5, 0.5, 0.5, 0.04);
        }
    }

    private Location findSafeBlink(Player player, double maxDist) {
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        Location lastSafe = player.getLocation();
        for (double d = 1.0; d <= maxDist; d += 0.8) {
            Location probe = player.getLocation().add(dir.clone().multiply(d));
            if (probe.getBlock().getType().isSolid() || probe.clone().add(0, 1, 0).getBlock().getType().isSolid()) {
                break;
            }
            lastSafe = probe;
        }
        lastSafe.setYaw(player.getLocation().getYaw());
        lastSafe.setPitch(player.getLocation().getPitch());
        return lastSafe;
    }

    private boolean isDungeonTarget(LivingEntity le) {
        return le instanceof Monster || plugin.getBossRigEngine().isManagedBoss(le);
    }

    public void clearPlayerState(UUID uuid) {
        cooldowns.remove(uuid);
        elixirCooldowns.remove(uuid);
        partyAtkBuffUntil.remove(uuid);
        basicComboCount.remove(uuid);
    }
}
