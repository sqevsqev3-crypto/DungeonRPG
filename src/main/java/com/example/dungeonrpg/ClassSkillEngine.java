package com.example.dungeonrpg;

import com.example.dungeonrpg.DungeonEnums.MidBossBuff;
import com.example.dungeonrpg.DungeonEnums.RpgClass;
import com.example.dungeonrpg.DungeonEnums.SkillDef;
import com.example.dungeonrpg.DungeonEnums.StatType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 7도구 = 7직업 던전 자동 스킬 모드 엔진.
 * - 핫바 1번(인덱스 0): 선택한 강화 무기 (평타 + +3 패시브)
 * - 핫바 2~5번(인덱스 1~4): 이동기(+5) · 스킬1(+6) · 스킬2(+7) · 궁극기(+8) — 누르면 즉시 발동 후 1번 슬롯 자동 복귀!
 * - 핫바 9번(인덱스 8): 즉시 회복 엘릭서 (쿨 18초, HP 55% 회복 + 디버프 정화)
 */
public final class ClassSkillEngine {

    private final DungeonRPGPlugin plugin;
    private final NamespacedKey skillTagKey;
    private final NamespacedKey elixirKey;
    private final Map<UUID, Map<Integer, Long>> cooldowns = new HashMap<>();
    private final Map<UUID, Long> elixirCooldowns = new HashMap<>();
    private final Map<UUID, Long> partyAtkBuffUntil = new HashMap<>();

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
                    Component.text("던전 내 9번 슬롯에서 즉시 사용 가능합니다.", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                    Component.text("효과: 최대 체력 55% 즉시 회복 + 디버프 정화", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false),
                    Component.text("쿨타임: " + plugin.getElixirCooldownSec() + "초", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
            ));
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
                    lore.add(Component.text("장비 +" + req + "강 이상 달성 시 해금됩니다!", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
                }
                meta.lore(lore);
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
        player.getWorld().spawnParticle(Particle.HEART, player.getLocation().add(0, 1.3, 0), 14, 0.5, 0.5, 0.5, 0.05);
        player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_DRINK, 1.0f, 1.3f);
        player.sendActionBar(Component.text("✦ [엘릭서 사용!] 체력 +" + String.format("%.1f", heal) + " 회복!", NamedTextColor.GREEN, TextDecoration.BOLD));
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
            player.sendActionBar(Component.text("[" + skill.name() + "] 장비 +" + req + "강 이상부터 사용 가능합니다!", NamedTextColor.RED));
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

        // 가속 스탯 + 질풍 버프 쿨감 계산
        int hastePts = plugin.getPlayerStat(player.getUniqueId(), StatType.HASTE);
        double cdr = Math.min(0.45, hastePts * 0.02 + (ps.midBuff == MidBossBuff.TEMPEST ? 0.25 : 0.0));
        long actualCdMs = Math.max(2_000L, Math.round(skill.cooldownSec() * 1000.0 * (1.0 - cdr)));
        pCd.put(hotbarSlot, now + actualCdMs);

        // 기본 스킬 공격력 계산 (강화 + 스탯 + 버프 + 직업)
        int strPts = plugin.getPlayerStat(player.getUniqueId(), StatType.STR);
        int agiPts = plugin.getPlayerStat(player.getUniqueId(), StatType.AGI);
        double basePower = (12.0 + ps.enhanceLevel * 3.8) * cls.dmgMult * skill.damageScale();
        basePower *= (1.0 + strPts * 0.03);
        if (ps.midBuff == MidBossBuff.ONSLAUGHT) basePower *= 1.22;
        if (now < partyAtkBuffUntil.getOrDefault(player.getUniqueId(), 0L)) basePower *= 1.20;

        // 치명타 판정
        double critChance = 0.15 + agiPts * 0.015 + (cls == RpgClass.ARCHER ? 0.15 : 0.0);
        boolean crit = ThreadLocalRandom.current().nextDouble() < critChance;
        if (crit) basePower *= 1.40;

        double staggerPower = skill.staggerPower() * cls.staggerMult;

        executeClassSkillVisualAndHit(player, cls, hotbarSlot, skill, basePower, staggerPower, crit, inst);
    }

    private void executeClassSkillVisualAndHit(Player player, RpgClass cls, int slot, SkillDef skill,
                                               double damage, double stagger, boolean crit,
                                               DungeonSessionManager.DungeonInstance inst) {
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        World w = player.getWorld();
        List<Player> party = inst.onlineParty();

        // 슬롯 1 (이동기 공통/직업별)
        if (slot == 1) {
            if (cls == RpgClass.ARCHER) {
                Vector back = dir.clone().multiply(-1.25).setY(0.45);
                player.setVelocity(back);
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 1, true, false, true));
                w.spawnParticle(Particle.CLOUD, player.getLocation(), 18, 0.5, 0.2, 0.5, 0.1);
                w.playSound(player.getLocation(), Sound.ENTITY_WIND_CHARGE_WIND_BURST, 0.9f, 1.4f);
            } else if (cls == RpgClass.MAGE || cls == RpgClass.REAPER) {
                Location dest = findSafeBlink(player, 8.0);
                w.spawnParticle(cls == RpgClass.MAGE ? Particle.PORTAL : Particle.SMOKE, player.getLocation().add(0, 1, 0), 22, 0.4, 0.6, 0.4, 0.1);
                player.teleport(dest);
                w.spawnParticle(cls == RpgClass.MAGE ? Particle.END_ROD : Particle.SOUL_FIRE_FLAME, dest.clone().add(0, 1, 0), 22, 0.4, 0.6, 0.4, 0.1);
                w.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.3f);
                hitNearbyEnemies(player, dest, 4.0, damage, stagger, skill.canCounter(), crit, inst);
            } else {
                Vector dash = dir.clone().setY(0.18).normalize().multiply(1.45);
                player.setVelocity(dash);
                w.spawnParticle(Particle.SWEEP_ATTACK, player.getLocation().add(0, 1, 0), 5, 0.8, 0.4, 0.8, 0.05);
                w.playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.0f, 1.2f);
                hitLineEnemies(player, eye, dir, 6.5, 2.5, damage, stagger, skill.canCounter(), crit, inst, Particle.CRIT);
            }
            if (cls == RpgClass.TIDAL_ORACLE) {
                for (Player ally : party) {
                    ally.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 0, true, false, true));
                }
            }
            player.sendActionBar(Component.text("✦ [" + skill.name() + "] 발동!", cls.color, TextDecoration.BOLD));
            return;
        }

        // 서포터 / 버프 스킬 처리
        if (cls == RpgClass.TIDAL_ORACLE && (slot == 2 || slot == 3 || slot == 4)) {
            if (slot == 2) {
                healParty(player, party, 0.30, 12.0, Particle.HEART);
                w.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.3f);
            } else if (slot == 3) {
                for (Player ally : party) {
                    ally.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 160, 1, true, false, true));
                    ally.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 120, 0, true, false, true));
                    w.spawnParticle(Particle.NAUTILUS, ally.getLocation().add(0, 1.2, 0), 16, 0.6, 0.6, 0.6, 0.1);
                }
                w.playSound(player.getLocation(), Sound.BLOCK_CONDUIT_ACTIVATE, 0.9f, 1.3f);
            } else {
                healParty(player, party, 0.65, 20.0, Particle.END_ROD);
                hitNearbyEnemies(player, player.getLocation(), 9.0, damage, stagger, skill.canCounter(), crit, inst);
                w.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
            }
            player.sendActionBar(Component.text("✦ [" + skill.name() + "] 파티 지원 발동!", NamedTextColor.AQUA, TextDecoration.BOLD));
            return;
        }

        if (cls == RpgClass.BERSERKER && slot == 3) {
            long until = System.currentTimeMillis() + 8_000L;
            for (Player ally : party) {
                partyAtkBuffUntil.put(ally.getUniqueId(), until);
                ally.sendActionBar(Component.text("🔥 [전장의 포효!] 8초간 공격력 +20%!", NamedTextColor.RED, TextDecoration.BOLD));
            }
            w.playSound(player.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 0.9f, 1.0f);
            hitNearbyEnemies(player, player.getLocation(), 6.5, damage, stagger, skill.canCounter(), crit, inst);
            return;
        }

        if (cls == RpgClass.BREAKER && slot == 3) {
            for (Player ally : party) {
                ally.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 140, 1, true, false, true));
                ally.sendActionBar(Component.text("🛡 [불굴의 방벽!] 보호막 전개!", NamedTextColor.GOLD, TextDecoration.BOLD));
            }
            w.playSound(player.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 0.8f);
            hitNearbyEnemies(player, player.getLocation(), 6.0, damage, stagger, skill.canCounter(), crit, inst);
            return;
        }

        // 공격형 스킬 1 / 스킬 2 / 궁극기 연출 & 타격
        if (slot == 2) {
            // 원거리/직선 스킬 1
            Particle p = switch (cls) {
                case MAGE -> Particle.FLAME;
                case ARCHER -> Particle.END_ROD;
                case REAPER -> Particle.SOUL_FIRE_FLAME;
                case BREAKER -> Particle.EXPLOSION;
                default -> Particle.SWEEP_ATTACK;
            };
            double range = (cls == RpgClass.ARCHER || cls == RpgClass.MAGE) ? 16.0 : 9.0;
            w.playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.0f, 1.1f);
            hitLineEnemies(player, eye, dir, range, 2.8, damage, stagger, skill.canCounter(), crit, inst, p);
        } else if (slot == 3) {
            // 광역 스킬 2
            Location center = (cls == RpgClass.ARCHER) ? player.getLocation().add(dir.clone().multiply(7.0)) : player.getLocation();
            Particle p = (cls == RpgClass.MAGE) ? Particle.SNOWFLAKE : Particle.FLAME;
            w.spawnParticle(p, center.clone().add(0, 1.0, 0), 40, 2.5, 0.8, 2.5, 0.08);
            w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.25f);
            hitNearbyEnemies(player, center, 6.0, damage, stagger, skill.canCounter(), crit, inst);
        } else if (slot == 4) {
            // 초화려 궁극기 (+8 해금!)
            Location targetCenter = player.getLocation().add(dir.clone().multiply(6.0));
            w.strikeLightningEffect(targetCenter);
            w.spawnParticle(Particle.EXPLOSION_EMITTER, targetCenter.clone().add(0, 1.5, 0), 2, 1.0, 0.5, 1.0, 0.05);
            w.spawnParticle(Particle.END_ROD, targetCenter.clone().add(0, 2.5, 0), 75, 3.2, 2.0, 3.2, 0.12);
            w.playSound(targetCenter, Sound.ENTITY_WITHER_SPAWN, 0.7f, 1.3f);
            hitNearbyEnemies(player, targetCenter, 8.5, damage, stagger, skill.canCounter(), crit, inst);
            for (Player ally : party) {
                ally.sendActionBar(Component.text("★ " + player.getName() + "의 궁극기 [" + skill.name() + "] 폭발! ★", cls.color, TextDecoration.BOLD));
            }
        }
    }

    private void hitLineEnemies(Player attacker, Location origin, Vector dir, double length, double width,
                                double dmg, double stagger, boolean canCounter, boolean crit,
                                DungeonSessionManager.DungeonInstance inst, Particle trail) {
        World w = origin.getWorld();
        if (w == null) return;
        for (double d = 1.5; d <= length; d += 1.2) {
            w.spawnParticle(trail, origin.clone().add(dir.clone().multiply(d)), 3, 0.25, 0.25, 0.25, 0.02);
        }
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
        for (Entity e : w.getNearbyEntities(center, radius, 5.0, radius)) {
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
            le.damage(finalDmg, attacker);
            inst.recordDamage(attacker.getUniqueId(), finalDmg);
            if (crit) {
                le.getWorld().spawnParticle(Particle.CRIT, le.getLocation().add(0, 1.2, 0), 10, 0.4, 0.4, 0.4, 0.1);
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
            ally.getWorld().spawnParticle(p, ally.getLocation().add(0, 1.4, 0), 12, 0.5, 0.5, 0.5, 0.04);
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
    }
}
