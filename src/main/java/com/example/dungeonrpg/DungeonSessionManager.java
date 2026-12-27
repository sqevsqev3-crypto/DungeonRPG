package com.example.dungeonrpg;

import com.example.dungeonrpg.DungeonEnums.Difficulty;
import com.example.dungeonrpg.DungeonEnums.DungeonTier;
import com.example.dungeonrpg.DungeonEnums.MidBossBuff;
import com.example.dungeonrpg.DungeonEnums.RpgClass;
import com.example.dungeonrpg.DungeonEnums.StatType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 파티 관리(2~4인) + 던전 인스턴스 격리 + 1→2→3구역 진행 + 전적표(MVP/DPS) + 보상/1시간 쿨타임 총괄.
 */
public final class DungeonSessionManager {

    public static final class Party {
        public UUID leader;
        public final Set<UUID> members = new LinkedHashSet<>();

        public Party(UUID leader) {
            this.leader = leader;
            this.members.add(leader);
        }

        public List<Player> onlineMembers() {
            List<Player> list = new ArrayList<>();
            for (UUID id : members) {
                Player p = Bukkit.getPlayer(id);
                if (p != null && p.isOnline()) list.add(p);
            }
            return list;
        }
    }

    public static final class ParticipantState {
        public final UUID playerId;
        public final String playerName;
        public final RpgClass rpgClass;
        public final int enhanceLevel;
        public final Location returnLocation;
        public final ItemStack[] savedHotbar = new ItemStack[9];
        public double totalDamage = 0.0;
        public int elixirsUsed = 0;
        public int deaths = 0;
        public MidBossBuff midBuff = null;

        public ParticipantState(Player p, RpgClass cls, int enh, Location safeReturn) {
            this.playerId = p.getUniqueId();
            this.playerName = p.getName();
            this.rpgClass = cls;
            this.enhanceLevel = enh;
            this.returnLocation = safeReturn.clone();
            for (int i = 0; i < 9; i++) {
                ItemStack s = p.getInventory().getItem(i);
                this.savedHotbar[i] = (s != null) ? s.clone() : null;
            }
        }
    }

    public enum Stage { ZONE1_SEALS, ZONE2_MIDBOSS, ZONE2_BUFF, ZONE3_FINALBOSS, COMPLETED }

    public static final class DungeonInstance {
        public final int instanceIndex;
        public final DungeonTier tier;
        public final Difficulty difficulty;
        public final DungeonWorldBuilder.ArenaLayout layout;
        public final Map<UUID, ParticipantState> participants = new LinkedHashMap<>();
        public final Set<Integer> brokenSeals = new HashSet<>();
        public final Map<Integer, List<Display>> sealDisplays = new HashMap<>();
        public final List<Display> decorDisplays = new ArrayList<>();
        public final List<LivingEntity> spawnedMobs = new ArrayList<>();
        public Stage stage = Stage.ZONE1_SEALS;
        public BossRigEngine.ActiveBoss currentBoss = null;
        public boolean finalBossSummoning = false;
        public final long startedAtMs = System.currentTimeMillis();

        public DungeonInstance(int instanceIndex, DungeonTier tier, Difficulty difficulty,
                               DungeonWorldBuilder.ArenaLayout layout) {
            this.instanceIndex = instanceIndex;
            this.tier = tier;
            this.difficulty = difficulty;
            this.layout = layout;
        }

        public List<Player> onlineParty() {
            List<Player> list = new ArrayList<>();
            for (UUID id : participants.keySet()) {
                Player p = Bukkit.getPlayer(id);
                if (p != null && p.isOnline()) list.add(p);
            }
            return list;
        }

        public void recordDamage(UUID pid, double dmg) {
            ParticipantState ps = participants.get(pid);
            if (ps != null && dmg > 0.0) ps.totalDamage += dmg;
        }

        public void recordElixirUsed(UUID pid) {
            ParticipantState ps = participants.get(pid);
            if (ps != null) ps.elixirsUsed += 1;
        }

        public void recordDeath(UUID pid) {
            ParticipantState ps = participants.get(pid);
            if (ps != null) ps.deaths += 1;
        }
    }

    private final DungeonRPGPlugin plugin;
    private final Map<UUID, Party> playerParties = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> pendingInvites = new ConcurrentHashMap<>(); // invited -> leader
    private final Map<UUID, DungeonInstance> playerInstances = new ConcurrentHashMap<>();
    private final List<DungeonInstance> activeInstances = new ArrayList<>();
    private int nextInstanceIndex = 0;

    public DungeonSessionManager(DungeonRPGPlugin plugin) {
        this.plugin = plugin;
    }

    // =========================================================================
    // 파티 관리 (최대 4인)
    // =========================================================================
    public Party getParty(UUID playerId) {
        return playerParties.get(playerId);
    }

    public Party getOrCreateParty(Player player) {
        Party p = playerParties.get(player.getUniqueId());
        if (p == null) {
            p = new Party(player.getUniqueId());
            playerParties.put(player.getUniqueId(), p);
        }
        return p;
    }

    public void createParty(Player player) {
        if (playerParties.containsKey(player.getUniqueId())) {
            player.sendMessage(Component.text("[파티] 이미 파티에 속해 있습니다.", NamedTextColor.RED));
            return;
        }
        Party party = new Party(player.getUniqueId());
        playerParties.put(player.getUniqueId(), party);
        player.sendMessage(Component.text("[파티] 파티를 생성했습니다! (/파티 초대 <닉네임>, 최대 " + plugin.getMaxPartySize() + "인)", NamedTextColor.GREEN));
    }

    public void invitePlayer(Player leader, Player target) {
        if (leader.equals(target)) {
            leader.sendMessage(Component.text("[파티] 자기 자신은 초대할 수 없습니다.", NamedTextColor.RED));
            return;
        }
        Party party = getOrCreateParty(leader);
        if (!party.leader.equals(leader.getUniqueId())) {
            leader.sendMessage(Component.text("[파티] 파티장만 초대할 수 있습니다.", NamedTextColor.RED));
            return;
        }
        if (party.members.size() >= plugin.getMaxPartySize()) {
            leader.sendMessage(Component.text("[파티] 최대 정원(" + plugin.getMaxPartySize() + "인)에 도달했습니다.", NamedTextColor.RED));
            return;
        }
        if (playerParties.containsKey(target.getUniqueId())) {
            leader.sendMessage(Component.text("[파티] 상대방이 이미 다른 파티에 속해 있습니다.", NamedTextColor.RED));
            return;
        }
        pendingInvites.put(target.getUniqueId(), leader.getUniqueId());
        leader.sendMessage(Component.text("[파티] " + target.getName() + "님에게 파티 초대를 보냈습니다.", NamedTextColor.AQUA));
        target.sendMessage(Component.text("[파티 초대] ", NamedTextColor.GOLD, TextDecoration.BOLD)
                .append(Component.text(leader.getName() + "님이 던전 파티에 초대했습니다! (/파티 수락)", NamedTextColor.YELLOW)));
        target.playSound(target.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.4f);
    }

    public void acceptInvite(Player player) {
        UUID leaderId = pendingInvites.remove(player.getUniqueId());
        if (leaderId == null) {
            player.sendMessage(Component.text("[파티] 대기 중인 파티 초대가 없습니다.", NamedTextColor.RED));
            return;
        }
        Party party = playerParties.get(leaderId);
        if (party == null) {
            player.sendMessage(Component.text("[파티] 해당 파티가 해산되었습니다.", NamedTextColor.RED));
            return;
        }
        if (party.members.size() >= plugin.getMaxPartySize()) {
            player.sendMessage(Component.text("[파티] 이미 정원이 가득 찼습니다.", NamedTextColor.RED));
            return;
        }
        party.members.add(player.getUniqueId());
        playerParties.put(player.getUniqueId(), party);
        for (Player m : party.onlineMembers()) {
            m.sendMessage(Component.text("[파티] " + player.getName() + "님이 파티에 합류했습니다! ("
                    + party.members.size() + "/" + plugin.getMaxPartySize() + ")", NamedTextColor.GREEN));
        }
    }

    public void leaveParty(Player player) {
        Party party = playerParties.remove(player.getUniqueId());
        if (party == null) {
            player.sendMessage(Component.text("[파티] 소속된 파티가 없습니다.", NamedTextColor.GRAY));
            return;
        }
        party.members.remove(player.getUniqueId());
        player.sendMessage(Component.text("[파티] 파티에서 탈퇴했습니다.", NamedTextColor.YELLOW));
        if (party.members.isEmpty()) return;
        if (party.leader.equals(player.getUniqueId())) {
            party.leader = party.members.iterator().next();
        }
        for (Player m : party.onlineMembers()) {
            m.sendMessage(Component.text("[파티] " + player.getName() + "님이 파티를 떠났습니다.", NamedTextColor.GRAY));
        }
    }

    public void kickMember(Player leader, String targetName) {
        Party party = playerParties.get(leader.getUniqueId());
        if (party == null || !party.leader.equals(leader.getUniqueId())) {
            leader.sendMessage(Component.text("[파티] 파티장만 추방할 수 있습니다.", NamedTextColor.RED));
            return;
        }
        UUID found = null;
        for (UUID uid : party.members) {
            if (uid.equals(leader.getUniqueId())) continue;
            Player p = Bukkit.getPlayer(uid);
            if (p != null && p.getName().equalsIgnoreCase(targetName)) {
                found = uid;
                break;
            }
        }
        if (found == null) {
            leader.sendMessage(Component.text("[파티] 해당 파티원을 찾을 수 없습니다.", NamedTextColor.RED));
            return;
        }
        party.members.remove(found);
        playerParties.remove(found);
        Player kicked = Bukkit.getPlayer(found);
        if (kicked != null) kicked.sendMessage(Component.text("[파티] 파티에서 추방되었습니다.", NamedTextColor.RED));
        leader.sendMessage(Component.text("[파티] " + targetName + "님을 추방했습니다.", NamedTextColor.YELLOW));
    }

    // =========================================================================
    // 던전 입장 · 진행 · 종료
    // =========================================================================
    public DungeonInstance getInstance(UUID playerId) {
        return playerInstances.get(playerId);
    }

    public boolean isInDungeon(Player p) {
        return p != null && playerInstances.containsKey(p.getUniqueId());
    }

    public void startDungeon(Player requester, DungeonTier tier, Difficulty diff) {
        Party party = getParty(requester.getUniqueId());
        List<Player> members = (party != null) ? party.onlineMembers() : List.of(requester);
        if (party != null && !party.leader.equals(requester.getUniqueId())) {
            requester.sendMessage(Component.text("[던전] 파티장만 던전 입장을 시작할 수 있습니다!", NamedTextColor.RED));
            return;
        }
        int minReq = plugin.isSoloMode() ? 1 : plugin.getMinPartySize();
        if (members.size() < minReq) {
            requester.sendMessage(Component.text("[던전] 최소 " + minReq + "인 이상 파티가 필요합니다! (/파티 초대 <닉네임>)", NamedTextColor.RED));
            return;
        }
        if (members.size() > plugin.getMaxPartySize()) {
            requester.sendMessage(Component.text("[던전] 최대 " + plugin.getMaxPartySize() + "인까지 입장 가능합니다!", NamedTextColor.RED));
            return;
        }

        // 전원 검증 (이미 던전 중 / 미해금 / 쿨타임 / 무기 선택 확인)
        Map<UUID, ItemStack> chosenWeapons = new HashMap<>();
        Map<UUID, RpgClass> chosenClasses = new HashMap<>();
        Map<UUID, Integer> chosenEnh = new HashMap<>();

        for (Player m : members) {
            if (isInDungeon(m)) {
                requester.sendMessage(Component.text("[던전] " + m.getName() + "님이 이미 다른 던전에 있습니다!", NamedTextColor.RED));
                return;
            }
            if (!plugin.isSoloMode() && !plugin.hasUnlockedDungeon(m.getUniqueId(), tier)) {
                requester.sendMessage(Component.text("[던전] " + m.getName() + "님이 아직 [" + tier.dungeonName + "] 야생 관문을 해금하지 않았습니다!", NamedTextColor.RED));
                return;
            }
            long cdRem = plugin.getCooldownRemainingSec(m.getUniqueId(), tier);
            if (!plugin.isSoloMode() && cdRem > 0L) {
                requester.sendMessage(Component.text("[던전] " + m.getName() + "님의 쿨타임이 " + (cdRem / 60 + 1) + "분 남았습니다!", NamedTextColor.RED));
                return;
            }
            ItemStack main = m.getInventory().getItemInMainHand();
            RpgClass cls = RpgClass.fromMaterial(main.getType());
            if (cls == null) {
                requester.sendMessage(Component.text("[던전] " + m.getName() + "님이 손에 직업 무기(검·도끼·활·곡괭이·삽·괭이·낚싯대·삼지창·철퇴)를 들고 있어야 합니다!", NamedTextColor.RED));
                m.sendMessage(Component.text("[던전] 입장할 직업 무기를 오른손에 들고 다시 시도해 주세요!", NamedTextColor.YELLOW));
                return;
            }
            int enh = plugin.getForgeBridge().getEnhanceLevel(main);
            chosenWeapons.put(m.getUniqueId(), main.clone());
            chosenClasses.put(m.getUniqueId(), cls);
            chosenEnh.put(m.getUniqueId(), enh);
        }

        World dw = plugin.getWorldBuilder().ensureDungeonWorld(plugin.getDungeonWorldName());
        if (dw == null) {
            requester.sendMessage(Component.text("[던전] 전용 월드 생성에 실패했습니다.", NamedTextColor.RED));
            return;
        }
        dw.setTime(tier.worldTime);

        int idx = nextInstanceIndex++;
        // 이전 세션/재시작으로 남은 잔여 보스·몹·디스플레이 완전 청소! (보스 2마리 중복 원천 차단!)
        purgeInstanceRegion(dw, idx);
        DungeonWorldBuilder.ArenaLayout layout = plugin.getWorldBuilder().buildInstance(dw, tier, idx);
        DungeonInstance inst = new DungeonInstance(idx, tier, diff, layout);

        Location fallbackOverworld = getSafeOverworldSpawn();
        for (Player m : members) {
            RpgClass cls = chosenClasses.get(m.getUniqueId());
            int enh = chosenEnh.get(m.getUniqueId());
            Location retLoc = m.getWorld().getName().equalsIgnoreCase(plugin.getDungeonWorldName())
                    ? fallbackOverworld : m.getLocation();
            ParticipantState ps = new ParticipantState(m, cls, enh, retLoc);
            inst.participants.put(m.getUniqueId(), ps);
            playerInstances.put(m.getUniqueId(), inst);

            // 인벤토리 내 엘릭서 수량 추출 (없으면 테스트/기본 2개 지원)
            int elixirs = extractElixirCount(m);
            if (elixirs <= 0) elixirs = 2;

            plugin.getSkillEngine().equipDungeonHotbar(m, chosenWeapons.get(m.getUniqueId()), cls, enh, elixirs);
            applyDungeonStats(m, ps);
            m.teleport(layout.spawnPoint());
            m.setHealth(getMaxHp(m));
            m.setFoodLevel(20);
            m.playSound(m.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.7f, 1.1f);
            m.showTitle(Title.title(
                    Component.text("T" + tier.tier + " · " + tier.dungeonName, tier.color, TextDecoration.BOLD),
                    Component.text(diff.label + " 난이도 · 직업 [" + cls.label + " +" + enh + "]", NamedTextColor.WHITE),
                    Title.Times.times(Duration.ofMillis(400), Duration.ofSeconds(3), Duration.ofMillis(700))
            ));
            m.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.DARK_GRAY));
            m.sendMessage(Component.text("[1구역: 모험 회랑] ", NamedTextColor.GOLD, TextDecoration.BOLD)
                    .append(Component.text("회랑의 봉인석 3개를 파괴하고 중간보스 돔으로 진입하세요!", NamedTextColor.WHITE)));
            m.sendMessage(Component.text("조작: 핫바 2~5번(스킬 자동 발동 후 1번 복귀) · 9번(즉시 회복 엘릭서)", NamedTextColor.AQUA));
            m.sendMessage(Component.text("퇴장: 언제든 /던전 퇴장 으로 마을 복귀 가능!", NamedTextColor.GRAY));
            m.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.DARK_GRAY));
        }

        spawnZone1GuardsAndSeals(inst);
        activeInstances.add(inst);
    }

    private void spawnZone1GuardsAndSeals(DungeonInstance inst) {
        World w = inst.layout.spawnPoint().getWorld();
        if (w == null) return;
        EntityType guardType = switch (inst.tier) {
            case ANCIENT_GROVE -> EntityType.ZOMBIE;
            case SUNLIT_TOMB -> EntityType.HUSK;
            case ABYSSAL_SANCTUM -> EntityType.DROWNED;
            case FROSTPEAK_CITADEL -> EntityType.STRAY;
            case SOUL_CATACOMB -> EntityType.SKELETON;
            case DIVINITY_GATE -> EntityType.WITHER_SKELETON;
            case PHANTOM_CITADEL -> EntityType.VINDICATOR;
            case ASTRAL_SANCTUARY -> EntityType.BREEZE;
        };
        double hp = 45.0 * inst.tier.tier * inst.difficulty.hpMult * 0.55;
        for (int sIdx = 0; sIdx < inst.layout.sealLocations().size(); sIdx++) {
            Location seal = inst.layout.sealLocations().get(sIdx);
            int num = sIdx + 1;
            List<Display> disp = new ArrayList<>();
            ItemDisplay crystal = w.spawn(seal.clone().add(0, 0.7, 0), ItemDisplay.class, d -> {
                d.setItemStack(new ItemStack(inst.tier.icon));
                d.setBrightness(new Display.Brightness(15, 15));
                d.setBillboard(Display.Billboard.CENTER);
                d.setTransformation(new Transformation(
                        new Vector3f(0, 0, 0), new AxisAngle4f(0, 0, 1, 0),
                        new Vector3f(2.0f, 2.0f, 2.0f), new AxisAngle4f(0, 0, 1, 0)
                ));
            });
            TextDisplay label = w.spawn(seal.clone().add(0, 2.1, 0), TextDisplay.class, td -> {
                td.text(Component.text("✦ 차원 봉인석 #" + num + " ✦\n", inst.tier.color, TextDecoration.BOLD)
                        .append(Component.text("주변 수호병 처치 또는 우클릭으로 봉인 파쇄!", NamedTextColor.YELLOW)));
                td.setBillboard(Display.Billboard.CENTER);
                td.setSeeThrough(true);
                td.setBrightness(new Display.Brightness(15, 15));
            });
            disp.add(crystal);
            disp.add(label);
            inst.sealDisplays.put(sIdx, disp);

            for (int i = 0; i < 3; i++) {
                double ox = (i - 1) * 2.6;
                Location sp = seal.clone().add(ox, 0.2, 2.2);
                LivingEntity mob = (LivingEntity) w.spawnEntity(sp, guardType);
                mob.customName(Component.text("[" + inst.tier.dungeonName + " 정예 수호병]", inst.tier.color));
                mob.setCustomNameVisible(true);
                mob.setRemoveWhenFarAway(false);
                AttributeInstance maxA = mob.getAttribute(Attribute.MAX_HEALTH);
                if (maxA != null) {
                    maxA.setBaseValue(hp);
                    mob.setHealth(hp);
                }
                inst.spawnedMobs.add(mob);
            }
        }
    }

    public void handleSealInteractOrBreak(Player player, Location blockLoc) {
        DungeonInstance inst = getInstance(player.getUniqueId());
        if (inst == null) return;
        if (inst.stage == Stage.COMPLETED) {
            if (inst.layout.finalBossCenter().distanceSquared(blockLoc) <= 25.0) {
                exitPlayerFromDungeon(player, true);
                player.sendMessage(Component.text("[던전] 퇴장 포탈을 통해 마을로 복귀했습니다!", NamedTextColor.GREEN));
            }
            return;
        }
        if (inst.stage == Stage.ZONE2_BUFF) {
            if (inst.layout.buffAltarPos().distanceSquared(blockLoc) <= 16.0) {
                ParticipantState ps = inst.participants.get(player.getUniqueId());
                if (ps != null && ps.midBuff == null) {
                    plugin.getUiManager().openMidBuffGui(player);
                } else {
                    advanceToZone3FinalBoss(inst);
                }
            }
            return;
        }
        if (inst.stage != Stage.ZONE1_SEALS) return;
        for (int i = 0; i < inst.layout.sealLocations().size(); i++) {
            if (inst.brokenSeals.contains(i)) continue;
            Location sl = inst.layout.sealLocations().get(i);
            if (sl.getWorld().equals(blockLoc.getWorld()) && sl.distanceSquared(blockLoc) <= 12.0) {
                inst.brokenSeals.add(i);
                sl.clone().subtract(0, 1.2, 0).getBlock().setType(Material.AIR, false);
                List<Display> ds = inst.sealDisplays.remove(i);
                if (ds != null) {
                    for (Display d : ds) if (d.isValid()) d.remove();
                }
                sl.getWorld().strikeLightningEffect(sl);
                sl.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, sl, 1, 0.3, 0.3, 0.3, 0.0);
                sl.getWorld().spawnParticle(Particle.END_ROD, sl, 45, 1.2, 1.2, 1.2, 0.16);
                for (Player m : inst.onlineParty()) {
                    m.playSound(m.getLocation(), Sound.BLOCK_GLASS_BREAK, 1.0f, 0.8f);
                    m.sendMessage(Component.text("✦ [봉인 파쇄!] ", NamedTextColor.AQUA, TextDecoration.BOLD)
                            .append(Component.text("(" + inst.brokenSeals.size() + " / 3) " + player.getName() + "님이 차원 봉인석을 산산조각냈습니다!", NamedTextColor.WHITE)));
                }
                if (inst.brokenSeals.size() >= 3) {
                    advanceToZone2MidBoss(inst);
                }
                return;
            }
        }
    }

    public void advanceToZone2MidBoss(DungeonInstance inst) {
        if (inst.stage != Stage.ZONE1_SEALS) return;
        inst.stage = Stage.ZONE2_MIDBOSS;
        List<Player> party = inst.onlineParty();
        double partyScale = 1.0 + Math.max(0, party.size() - 1) * 0.45;
        inst.currentBoss = plugin.getBossRigEngine().spawnMidBoss(
                inst.layout.midBossCenter(), inst.tier, inst.difficulty,
                partyScale * plugin.getAdminHpMult(), plugin.getAdminAtkMult(), party
        );
        for (Player m : party) {
            m.playSound(m.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.7f, 1.1f);
            m.sendMessage(Component.text("⚔ [2구역 개방!] 중간보스가 원형 돔에 강림했습니다!", NamedTextColor.GOLD, TextDecoration.BOLD));
        }
    }

    public void onMidBossDefeated(DungeonInstance inst) {
        if (inst.stage != Stage.ZONE2_MIDBOSS) return;
        inst.stage = Stage.ZONE2_BUFF;
        inst.currentBoss = null;
        inst.decorDisplays.addAll(plugin.getWorldBuilder().buildBuffAltar(inst.layout.buffAltarPos(), inst.tier));
        plugin.getWorldBuilder().openBossGate(inst.layout.midGatePos());
        List<Player> party = inst.onlineParty();
        for (Player m : party) {
            m.playSound(m.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.2f);
            m.sendMessage(Component.text("★ [중간보스 격파!] ", NamedTextColor.GREEN, TextDecoration.BOLD)
                    .append(Component.text("3택1 축복을 선택하면 즉시 최종 보스 대성전으로 입장합니다!", NamedTextColor.YELLOW)));
            plugin.getUiManager().openMidBuffGui(m);
        }
        // 12초 내 미선택 시 자동 진입
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (inst.stage == Stage.ZONE2_BUFF && !inst.finalBossSummoning) {
                advanceToZone3FinalBoss(inst);
            }
        }, 240L);
    }

    public void selectMidBuff(Player player, MidBossBuff buff) {
        DungeonInstance inst = getInstance(player.getUniqueId());
        if (inst == null) return;
        ParticipantState ps = inst.participants.get(player.getUniqueId());
        if (ps == null) return;
        ps.midBuff = buff;
        applyDungeonStats(player, ps);
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.4f);
        player.sendMessage(Component.text("✦ [" + buff.label + "] ", buff.color, TextDecoration.BOLD)
                .append(Component.text(buff.desc + " 적용 완료!", NamedTextColor.WHITE)));
        player.closeInventory();

        // 파티 전원 선택 완료 시 즉시 최종 보스 대성전으로 진입!
        boolean allPicked = true;
        for (ParticipantState s : inst.participants.values()) {
            if (s.midBuff == null) { allPicked = false; break; }
        }
        if (allPicked && inst.stage == Stage.ZONE2_BUFF) {
            advanceToZone3FinalBoss(inst);
        }
    }

    public void advanceToZone3FinalBoss(DungeonInstance inst) {
        if (inst.stage == Stage.ZONE3_FINALBOSS || inst.stage == Stage.COMPLETED || inst.finalBossSummoning) return;
        inst.finalBossSummoning = true;
        inst.stage = Stage.ZONE3_FINALBOSS;
        plugin.getWorldBuilder().openBossGate(inst.layout.midGatePos());

        // 1단계: 모든 파티원을 최종 보스 대성전 입구로 먼저 이동시켜 청크를 100% 로드!
        List<Player> party = inst.onlineParty();
        for (Player m : party) {
            m.teleport(inst.layout.finalArenaEntry());
            m.playSound(m.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.8f, 0.9f);
            m.sendMessage(Component.text("☠ [3구역: 최종 보스 대성전] 잠시 후 최종 보스가 눈앞에 강림합니다!", NamedTextColor.RED, TextDecoration.BOLD));
        }

        // 2단계: 12틱(0.6초) 뒤 청크/클라이언트 로드 완료 후 눈앞에 웅장하게 최종 보스 강림!
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (inst.stage != Stage.ZONE3_FINALBOSS) return;
            List<Player> liveParty = inst.onlineParty();
            if (liveParty.isEmpty()) return;
            double partyScale = 1.0 + Math.max(0, liveParty.size() - 1) * 0.50;
            inst.currentBoss = plugin.getBossRigEngine().spawnFinalBoss(
                    inst.layout.finalBossCenter(), inst.tier, inst.difficulty,
                    partyScale * plugin.getAdminHpMult(), plugin.getAdminAtkMult(), liveParty
            );
            for (Player m : liveParty) {
                m.playSound(m.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 0.8f);
                m.showTitle(Title.title(
                        Component.text("☠ " + inst.tier.bossName, inst.tier.color, TextDecoration.BOLD),
                        Component.text(inst.tier.subtitle, NamedTextColor.GOLD),
                        Title.Times.times(Duration.ofMillis(400), Duration.ofSeconds(3), Duration.ofMillis(800))
                ));
            }
        }, 12L);
    }

    public void onBossDeath(LivingEntity entity) {
        for (DungeonInstance inst : new ArrayList<>(activeInstances)) {
            if (inst.currentBoss != null && inst.currentBoss.entity.getUniqueId().equals(entity.getUniqueId())) {
                plugin.getBossRigEngine().cleanupBoss(entity.getUniqueId());
                if (inst.stage == Stage.ZONE2_MIDBOSS) {
                    onMidBossDefeated(inst);
                } else if (inst.stage == Stage.ZONE3_FINALBOSS) {
                    onFinalBossDefeated(inst);
                }
                return;
            }
        }
    }

    private void onFinalBossDefeated(DungeonInstance inst) {
        inst.stage = Stage.COMPLETED;
        inst.currentBoss = null;
        long elapsedSec = Math.max(1L, (System.currentTimeMillis() - inst.startedAtMs) / 1000L);
        List<ParticipantState> sorted = inst.participants.values().stream()
                .sorted(Comparator.comparingDouble((ParticipantState ps) -> ps.totalDamage).reversed())
                .toList();
        ParticipantState mvp = sorted.isEmpty() ? null : sorted.get(0);

        List<Player> party = inst.onlineParty();
        for (Player p : party) {
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
            p.showTitle(Title.title(
                    Component.text("★ 던전 클리어! ★", NamedTextColor.GOLD, TextDecoration.BOLD),
                    Component.text(inst.tier.bossName + " 토벌 완료 (" + elapsedSec + "초)", NamedTextColor.AQUA),
                    Title.Times.times(Duration.ofMillis(400), Duration.ofSeconds(4), Duration.ofMillis(800))
            ));
            // 전적표 출력!
            p.sendMessage(Component.text("━━━━━━━━━━ 🏆 레이드 클리어 전적표 ━━━━━━━━━━", NamedTextColor.GOLD, TextDecoration.BOLD));
            p.sendMessage(Component.text("던전: " + inst.tier.dungeonName + " [" + inst.difficulty.label + "] · 소요 시간: "
                    + (elapsedSec / 60) + "분 " + (elapsedSec % 60) + "초", NamedTextColor.YELLOW));
            if (mvp != null) {
                p.sendMessage(Component.text("👑 MVP: ", NamedTextColor.GOLD, TextDecoration.BOLD)
                        .append(Component.text(mvp.playerName + " (총 딜량 " + String.format("%,.0f", mvp.totalDamage)
                                + " · DPS " + String.format("%.1f", mvp.totalDamage / elapsedSec) + ")", NamedTextColor.AQUA)));
            }
            for (ParticipantState ps : sorted) {
                double dps = ps.totalDamage / elapsedSec;
                p.sendMessage(Component.text(" • " + ps.playerName + " [" + ps.rpgClass.label + "] ", ps.rpgClass.color)
                        .append(Component.text("딜 " + String.format("%,.0f", ps.totalDamage)
                                + " | DPS " + String.format("%.1f", dps)
                                + " | 엘릭서 " + ps.elixirsUsed + "회 | 사망 " + ps.deaths + "회", NamedTextColor.WHITE)));
            }
            p.sendMessage(Component.text("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━", NamedTextColor.GOLD));

            // 보상 지급 & 쿨타임 설정!
            grantClearRewards(p, inst.tier, inst.difficulty);
            plugin.setClearCooldown(p.getUniqueId(), inst.tier);
            plugin.unlockDungeon(p.getUniqueId(), inst.tier);
        }

        // 클리어 퇴장 포탈 제단 생성 (우클릭 또는 8초 후 자동 복귀!)
        Location exitLoc = inst.layout.finalBossCenter().clone();
        exitLoc.getBlock().setType(Material.BEACON, false);
        TextDisplay exitHolo = exitLoc.getWorld().spawn(exitLoc.clone().add(0, 2.2, 0), TextDisplay.class, td -> {
            td.text(Component.text("★ 던전 토벌 완료! ★\n", NamedTextColor.GOLD, TextDecoration.BOLD)
                    .append(Component.text("8초 뒤 자동 복귀 · 즉시 나가기: /던전 퇴장", NamedTextColor.GREEN)));
            td.setBillboard(Display.Billboard.CENTER);
            td.setSeeThrough(true);
            td.setBrightness(new Display.Brightness(15, 15));
        });
        inst.decorDisplays.add(exitHolo);

        // 8초 후 마을(오버월드) 자동 복귀 + 즉시 퇴장 안내!
        for (Player p : party) {
            p.sendMessage(Component.text("✦ 8초 뒤 자동으로 마을로 복귀합니다! (즉시 복귀: /던전 퇴장)", NamedTextColor.GREEN, TextDecoration.BOLD));
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> finishAndCleanupInstance(inst), 160L);
    }

    public Location getSafeOverworldSpawn() {
        for (World w : Bukkit.getWorlds()) {
            if (w.getEnvironment() == World.Environment.NORMAL
                    && !w.getName().equalsIgnoreCase(plugin.getDungeonWorldName())) {
                return w.getSpawnLocation();
            }
        }
        return Bukkit.getWorlds().get(0).getSpawnLocation();
    }

    public void purgeInstanceRegion(World dw, int instanceIndex) {
        if (dw == null) return;
        int minX = instanceIndex * 512 - 120;
        int maxX = instanceIndex * 512 + 120;
        for (Entity e : new ArrayList<>(dw.getEntities())) {
            if (e instanceof Player) continue;
            double ex = e.getLocation().getX();
            if (ex >= minX && ex <= maxX) {
                e.remove();
            }
        }
    }

    public void purgeOrphanedEntities(World dw) {
        if (dw == null) return;
        for (Entity e : new ArrayList<>(dw.getEntities())) {
            if (!(e instanceof Player)) e.remove();
        }
    }

    private void grantClearRewards(Player player, DungeonTier tier, Difficulty diff) {
        long gold = Math.round(tier.baseGoldReward * diff.goldMult);
        plugin.getForgeBridge().depositGold(player, gold);
        plugin.getForgeBridge().giveGachaTicket(player, diff.gachaTickets);
        Map<Integer, ItemStack> elxLeft = player.getInventory().addItem(plugin.getSkillEngine().createElixir(diff.elixirReward));
        for (ItemStack d : elxLeft.values()) player.getWorld().dropItemNaturally(player.getLocation(), d);

        List<String> bonusDrops = new ArrayList<>();
        bonusDrops.add("엘릭서 " + diff.elixirReward + "개");
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double highTierBoost = 1.0 + (tier.tier - 1) * 0.12;

        if (diff.legTicketChance > 0 && rng.nextDouble() < Math.min(0.95, diff.legTicketChance * highTierBoost)) {
            plugin.getForgeBridge().giveLegendaryTicket(player, 1);
            bonusDrops.add("전설 각인 랜덤권 1장");
        }
        if (diff.mythTicketChance > 0 && rng.nextDouble() < Math.min(0.75, diff.mythTicketChance * highTierBoost)) {
            plugin.getForgeBridge().giveMythicTicket(player, 1);
            bonusDrops.add("★신화 각인 랜덤권 1장★");
        }
        if (diff.protectChance > 0 && rng.nextDouble() < Math.min(1.0, diff.protectChance * highTierBoost)) {
            plugin.getForgeBridge().giveProtectTicket(player, 1);
            bonusDrops.add("하락 방지권 1장");
        }
        player.sendMessage(Component.text("[클리어 보상] ", NamedTextColor.GREEN, TextDecoration.BOLD)
                .append(Component.text(String.format("%,d원 + 뽑기권 %d장 + ", gold, diff.gachaTickets)
                        + String.join(", ", bonusDrops), NamedTextColor.GOLD)));
    }

    public void skipCurrentStage(Player admin) {
        DungeonInstance inst = getInstance(admin.getUniqueId());
        if (inst == null) {
            admin.sendMessage(Component.text("[던전관리] 던전 안에서만 스킵할 수 있습니다.", NamedTextColor.RED));
            return;
        }
        switch (inst.stage) {
            case ZONE1_SEALS -> {
                inst.brokenSeals.addAll(List.of(0, 1, 2));
                for (List<Display> ds : inst.sealDisplays.values()) {
                    for (Display d : ds) if (d.isValid()) d.remove();
                }
                inst.sealDisplays.clear();
                advanceToZone2MidBoss(inst);
                admin.teleport(inst.layout.midBossCenter().clone().add(0, 0, -10));
            }
            case ZONE2_MIDBOSS -> {
                if (inst.currentBoss != null) {
                    plugin.getBossRigEngine().cleanupBoss(inst.currentBoss.entity.getUniqueId());
                }
                onMidBossDefeated(inst);
            }
            case ZONE2_BUFF -> {
                advanceToZone3FinalBoss(inst);
            }
            case ZONE3_FINALBOSS -> {
                if (inst.currentBoss != null) {
                    plugin.getBossRigEngine().cleanupBoss(inst.currentBoss.entity.getUniqueId());
                }
                onFinalBossDefeated(inst);
            }
            default -> {}
        }
        admin.sendMessage(Component.text("[던전관리] 구역 이동 완료! (현재 단계: " + inst.stage + ")", NamedTextColor.AQUA));
    }

    public void tickAmbientEffects() {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (DungeonInstance inst : activeInstances) {
            Particle p = switch (inst.tier) {
                case ANCIENT_GROVE -> Particle.SPORE_BLOSSOM_AIR;
                case SUNLIT_TOMB -> Particle.FALLING_DUST;
                case ABYSSAL_SANCTUM -> Particle.NAUTILUS;
                case FROSTPEAK_CITADEL -> Particle.SNOWFLAKE;
                case SOUL_CATACOMB -> Particle.SOUL_FIRE_FLAME;
                case DIVINITY_GATE -> Particle.FLAME;
                case PHANTOM_CITADEL -> Particle.PORTAL;
                case ASTRAL_SANCTUARY -> Particle.END_ROD;
            };
            for (Player m : inst.onlineParty()) {
                Location l = m.getLocation();
                if (p == Particle.FALLING_DUST) {
                    m.spawnParticle(Particle.END_ROD, l.clone().add(rng.nextDouble(-10, 10), rng.nextDouble(1, 7), rng.nextDouble(-10, 10)), 2, 0.5, 0.5, 0.5, 0.01);
                } else {
                    m.spawnParticle(p, l.clone().add(0, 3.5, 0), 14, 11.0, 4.0, 11.0, 0.02);
                }
            }
            // 살아있는 봉인석 회전 레이저 파티클 표시
            if (inst.stage == Stage.ZONE1_SEALS) {
                for (int idx : inst.sealDisplays.keySet()) {
                    Location sl = inst.layout.sealLocations().get(idx);
                    sl.getWorld().spawnParticle(Particle.END_ROD, sl.clone().add(0, 0.5, 0), 4, 0.5, 0.6, 0.5, 0.02);
                }
            }
        }
    }

    public void exitPlayerFromDungeon(Player player, boolean restoreInv) {
        DungeonInstance inst = playerInstances.remove(player.getUniqueId());
        if (inst == null) return;
        ParticipantState ps = inst.participants.remove(player.getUniqueId());
        clearDungeonStats(player);
        plugin.getSkillEngine().clearPlayerState(player.getUniqueId());
        if (ps != null && restoreInv) {
            for (int i = 0; i < 9; i++) {
                player.getInventory().setItem(i, ps.savedHotbar[i]);
            }
            Location dest = (ps.returnLocation != null && ps.returnLocation.getWorld() != null
                    && !ps.returnLocation.getWorld().getName().equalsIgnoreCase(plugin.getDungeonWorldName()))
                    ? ps.returnLocation : getSafeOverworldSpawn();
            player.teleport(dest);
        } else if (player.getWorld().getName().equalsIgnoreCase(plugin.getDungeonWorldName())) {
            player.teleport(getSafeOverworldSpawn());
        }
        if (inst.participants.isEmpty()) {
            finishAndCleanupInstance(inst);
        }
    }

    public void finishAndCleanupInstance(DungeonInstance inst) {
        activeInstances.remove(inst);
        if (inst.currentBoss != null) {
            plugin.getBossRigEngine().cleanupBoss(inst.currentBoss.entity.getUniqueId());
            inst.currentBoss = null;
        }
        for (LivingEntity m : inst.spawnedMobs) {
            if (m != null && m.isValid()) m.remove();
        }
        inst.spawnedMobs.clear();
        for (List<Display> ds : inst.sealDisplays.values()) {
            for (Display d : ds) if (d != null && d.isValid()) d.remove();
        }
        inst.sealDisplays.clear();
        for (Display d : inst.decorDisplays) {
            if (d != null && d.isValid()) d.remove();
        }
        inst.decorDisplays.clear();
        for (UUID pid : new ArrayList<>(inst.participants.keySet())) {
            Player p = Bukkit.getPlayer(pid);
            if (p != null && p.isOnline()) {
                exitPlayerFromDungeon(p, true);
            } else {
                playerInstances.remove(pid);
            }
        }
    }

    public void cleanupAll() {
        for (DungeonInstance inst : new ArrayList<>(activeInstances)) {
            finishAndCleanupInstance(inst);
        }
    }

    public Map<UUID, List<Player>> collectBossParties() {
        Map<UUID, List<Player>> map = new HashMap<>();
        for (DungeonInstance inst : activeInstances) {
            if (inst.currentBoss != null) {
                map.put(inst.currentBoss.entity.getUniqueId(), inst.onlineParty());
            }
        }
        return map;
    }

    private void applyDungeonStats(Player p, ParticipantState ps) {
        clearDungeonStats(p);
        int vit = plugin.getPlayerStat(p.getUniqueId(), StatType.VIT);
        int agi = plugin.getPlayerStat(p.getUniqueId(), StatType.AGI);
        int haste = plugin.getPlayerStat(p.getUniqueId(), StatType.HASTE);

        double bonusHp = vit * 1.5 + (ps.rpgClass.hpMult - 1.0) * 20.0
                + (ps.midBuff == MidBossBuff.FORTRESS ? 6.0 : 0.0);
        double bonusSpd = agi * 0.01 + (ps.midBuff == MidBossBuff.TEMPEST ? 0.15 : 0.0);
        double bonusAtkSpd = haste * 0.015;

        addMod(p, Attribute.MAX_HEALTH, "dungeon_vit", bonusHp, AttributeModifier.Operation.ADD_NUMBER);
        addMod(p, Attribute.MOVEMENT_SPEED, "dungeon_agi", bonusSpd, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        addMod(p, Attribute.ATTACK_SPEED, "dungeon_haste", bonusAtkSpd, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
    }

    private void clearDungeonStats(Player p) {
        removeMod(p, Attribute.MAX_HEALTH, "dungeon_vit");
        removeMod(p, Attribute.MOVEMENT_SPEED, "dungeon_agi");
        removeMod(p, Attribute.ATTACK_SPEED, "dungeon_haste");
        double maxHp = getMaxHp(p);
        if (p.getHealth() > maxHp) p.setHealth(Math.max(1.0, maxHp));
    }

    private void addMod(Player p, Attribute attr, String keyName, double amt, AttributeModifier.Operation op) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null || Math.abs(amt) < 0.0001) return;
        org.bukkit.NamespacedKey key = new org.bukkit.NamespacedKey(plugin, keyName);
        if (inst.getModifier(key) != null) inst.removeModifier(key);
        inst.addTransientModifier(new AttributeModifier(key, amt, op));
    }

    private void removeMod(Player p, Attribute attr, String keyName) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) return;
        org.bukkit.NamespacedKey key = new org.bukkit.NamespacedKey(plugin, keyName);
        if (inst.getModifier(key) != null) inst.removeModifier(key);
    }

    private double getMaxHp(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.MAX_HEALTH);
        return a != null ? a.getValue() : 20.0;
    }

    private int extractElixirCount(Player p) {
        int count = 0;
        for (int i = 9; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (plugin.getSkillEngine().isElixir(s)) {
                count += s.getAmount();
                p.getInventory().setItem(i, null);
            }
        }
        return Math.min(16, count);
    }
}
