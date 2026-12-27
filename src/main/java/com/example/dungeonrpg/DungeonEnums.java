package com.example.dungeonrpg;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;

import java.util.Arrays;
import java.util.List;

/**
 * DungeonRPG v1.0.0 핵심 도메인 열거형:
 * - 8대 보스 던전 (거미 완전 제외 · T5~T8 사진 4종 모티브 초대형 웅장 아레나)
 * - 4단계 난이도 (보통 / 어려움 / 지옥 / 신화)
 * - 7도구 = 7직업 (삼지창/철퇴 완벽 호환) + 35종 스킬
 * - 던전 전용 스탯 & 중간보스 3택1 버프
 */
public final class DungeonEnums {

    private DungeonEnums() {}

    public enum DungeonTier {
        ANCIENT_GROVE(
                1, "ancient_grove", "고대 숲의 성역", "태고의 수호자 · 실바누스",
                "이끼 낀 거목 회랑과 고대 세계수의 심장부",
                Material.OAK_SAPLING, NamedTextColor.GREEN,
                180, 22, 4, 420.0, 7.5, 100.0, 2_500L, 18000L
        ),
        SUNLIT_TOMB(
                2, "sunlit_tomb", "태양 사막의 피라미드", "황금 파라오 · 아누비스",
                "사암 오벨리스크와 모래 폭풍이 휘몰아치는 황금 석실",
                Material.SANDSTONE, NamedTextColor.YELLOW,
                185, 24, 5, 620.0, 9.0, 125.0, 4_000L, 6000L
        ),
        ABYSSAL_SANCTUM(
                3, "abyssal_sanctum", "심해의 프리즈머린 신전", "심해의 군주 · 레비아탄 아바타",
                "바다 랜턴이 일렁이는 수중 대성당과 소용돌이 제단",
                Material.PRISMARINE_CRYSTALS, NamedTextColor.AQUA,
                190, 26, 6, 860.0, 10.5, 150.0, 6_000L, 14000L
        ),
        FROSTPEAK_CITADEL(
                4, "frostpeak_citadel", "만년설의 빙결 요새", "빙결 군주 · 보레아스",
                "빙하 다리를 건너 도달하는 얼어붙은 설산 성채",
                Material.PACKED_ICE, NamedTextColor.WHITE,
                195, 28, 7, 1150.0, 12.0, 175.0, 8_500L, 13500L
        ),
        SOUL_CATACOMB(
                5, "soul_catacomb", "영혼의 지하 대성당", "영혼의 해골 거신 · 스켈레톤 콜로서스",
                "푸른 영혼 랜턴과 높이 38칸 고딕 아치가 솟은 지하 성당",
                Material.SOUL_LANTERN, NamedTextColor.DARK_AQUA,
                200, 38, 8, 1650.0, 14.5, 220.0, 12_000L, 18000L
        ),
        DIVINITY_GATE(
                6, "divinity_gate", "신성의 황금 지옥문", "약속된 황금 패왕 · 라단",
                "용암 협곡 너머 하늘로 갈라진 거대 석문과 황금 빛기둥의 대전장",
                Material.GILDED_BLACKSTONE, NamedTextColor.GOLD,
                210, 46, 9, 2300.0, 17.5, 260.0, 17_000L, 23200L
        ),
        PHANTOM_CITADEL(
                7, "phantom_citadel", "몽환의 심연 성채", "몽환의 심연 여제 · 아브렐슈드",
                "보랏빛 허공 위에 부서진 흑요석 기둥과 차원 아치가 떠 있는 성채",
                Material.AMETHYST_CLUSTER, NamedTextColor.LIGHT_PURPLE,
                215, 48, 10, 3200.0, 20.5, 310.0, 24_000L, 18000L
        ),
        ASTRAL_SANCTUARY(
                8, "astral_sanctuary", "성좌의 천공 대성전", "성좌의 창세 천룡 · 아스트랄 드래곤",
                "끝없는 별하늘 위 백수정 제단과 3중 성좌 고리가 회전하는 신화 전당",
                Material.NETHER_STAR, NamedTextColor.BLUE,
                220, 54, 10, 4500.0, 24.0, 380.0, 35_000L, 18000L
        );

        public final int tier;
        public final String id;
        public final String dungeonName;
        public final String bossName;
        public final String subtitle;
        public final Material icon;
        public final NamedTextColor color;
        public final int lengthBlocks;
        public final int ceilingHeight;
        public final int recommendedEnhance;
        public final double baseBossHp;
        public final double baseBossAtk;
        public final double baseStaggerMax;
        public final long baseGoldReward;
        public final long worldTime;

        DungeonTier(int tier, String id, String dungeonName, String bossName, String subtitle,
                    Material icon, NamedTextColor color, int lengthBlocks, int ceilingHeight,
                    int recommendedEnhance, double baseBossHp, double baseBossAtk,
                    double baseStaggerMax, long baseGoldReward, long worldTime) {
            this.tier = tier;
            this.id = id;
            this.dungeonName = dungeonName;
            this.bossName = bossName;
            this.subtitle = subtitle;
            this.icon = icon;
            this.color = color;
            this.lengthBlocks = lengthBlocks;
            this.ceilingHeight = ceilingHeight;
            this.recommendedEnhance = recommendedEnhance;
            this.baseBossHp = baseBossHp;
            this.baseBossAtk = baseBossAtk;
            this.baseStaggerMax = baseStaggerMax;
            this.baseGoldReward = baseGoldReward;
            this.worldTime = worldTime;
        }

        public static DungeonTier fromId(String raw) {
            if (raw == null) return null;
            for (DungeonTier t : values()) {
                if (t.id.equalsIgnoreCase(raw) || t.name().equalsIgnoreCase(raw)
                        || String.valueOf(t.tier).equals(raw)) {
                    return t;
                }
            }
            return null;
        }

        public boolean isHighTier() {
            return tier >= 5;
        }
    }

    public enum Difficulty {
        NORMAL("보통", NamedTextColor.GREEN, Material.LIME_CONCRETE, 1.0, 1.0, 1.0, 2, 0.0, 0.0, 0.0),
        HARD("어려움", NamedTextColor.AQUA, Material.LIGHT_BLUE_CONCRETE, 1.55, 1.25, 1.5, 4, 0.12, 0.0, 0.15),
        HELL("지옥", NamedTextColor.RED, Material.RED_CONCRETE, 2.35, 1.60, 2.3, 6, 0.35, 0.08, 0.45),
        MYTHIC("신화", NamedTextColor.LIGHT_PURPLE, Material.PURPLE_CONCRETE, 3.40, 2.00, 3.5, 10, 0.70, 0.25, 1.00);

        public final String label;
        public final NamedTextColor color;
        public final Material icon;
        public final double hpMult;
        public final double atkMult;
        public final double goldMult;
        public final int gachaTickets;
        public final double legTicketChance;
        public final double mythTicketChance;
        public final double fragmentChance;

        Difficulty(String label, NamedTextColor color, Material icon,
                   double hpMult, double atkMult, double goldMult,
                   int gachaTickets, double legTicketChance, double mythTicketChance, double fragmentChance) {
            this.label = label;
            this.color = color;
            this.icon = icon;
            this.hpMult = hpMult;
            this.atkMult = atkMult;
            this.goldMult = goldMult;
            this.gachaTickets = gachaTickets;
            this.legTicketChance = legTicketChance;
            this.mythTicketChance = mythTicketChance;
            this.fragmentChance = fragmentChance;
        }

        public Difficulty next() {
            Difficulty[] v = values();
            return v[(ordinal() + 1) % v.length];
        }
    }

    public enum RpgClass {
        BLADEMASTER(
                "검사 · 창술사", "검 / 삼지창", NamedTextColor.AQUA, Material.DIAMOND_SWORD,
                1.0, 1.0, 1.0,
                new SkillDef("연환 참격", "평타 3타마다 전방 검기 추가 피해 (+3)", 0, 1.0, 8.0, false, Material.IRON_SWORD),
                new SkillDef("질풍 돌진", "전방 7칸 고속 돌진 + 경로 베기 (+5)", 6, 1.3, 14.0, true, Material.FEATHER),
                new SkillDef("검기 파동", "전방 직선 10칸 관통 검기 발사 (+6)", 8, 1.8, 18.0, true, Material.LIGHT_BLUE_DYE),
                new SkillDef("회전 난무", "주변 4.5칸 고속 3연타 검풍 (+7)", 12, 2.3, 24.0, false, Material.NETHER_STAR),
                new SkillDef("천검 강림", "전방 7칸 하늘에서 황금 천검 폭격 (+8)", 28, 4.2, 42.0, false, Material.BEACON)
        ),
        BERSERKER(
                "광전사", "도끼", NamedTextColor.RED, Material.NETHERITE_AXE,
                1.12, 1.10, 1.15,
                new SkillDef("분노의 강타", "잃은 체력 비례 최대 +25% 피해 (+3)", 0, 1.0, 12.0, false, Material.IRON_AXE),
                new SkillDef("피의 도약", "전방 도약 후 착지 충격파 (+5)", 7, 1.5, 22.0, true, Material.RABBIT_FOOT),
                new SkillDef("회전 도끼", "주변 5칸 광역 선풍 참격 + 흡혈 (+6)", 9, 2.1, 24.0, false, Material.RED_DYE),
                new SkillDef("전장의 포효", "파티 공격력 +20% (8초) + 적 경직 (+7)", 15, 1.4, 30.0, true, Material.GOAT_HORN),
                new SkillDef("대격변 파쇄", "전방 대지 붕괴 + 초대형 화염 폭파 (+8)", 30, 4.8, 55.0, false, Material.MAGMA_CREAM)
        ),
        ARCHER(
                "궁수", "활 / 쇠뇌", NamedTextColor.GREEN, Material.BOW,
                1.08, 0.90, 0.85,
                new SkillDef("매의 눈", "원거리 적중 시 치명타 확률 +15% (+3)", 0, 1.0, 6.0, false, Material.ARROW),
                new SkillDef("후방 회피", "뒤로 6칸 도약 + 신속 II 3초 (+5)", 6, 0.8, 10.0, false, Material.WIND_CHARGE),
                new SkillDef("관통 성광시", "직선 18칸 관통 광선 화살 (+6)", 8, 2.0, 16.0, true, Material.SPECTRAL_ARROW),
                new SkillDef("폭풍 화살비", "지정 전방 5칸 범위 화살 폭격 (+7)", 13, 2.6, 20.0, false, Material.TIPPED_ARROW),
                new SkillDef("별빛 저격", "초고속 성광 일직선 극딜 레이저 (+8)", 26, 4.6, 36.0, true, Material.END_ROD)
        ),
        BREAKER(
                "파쇄자", "곡괭이 / 철퇴", NamedTextColor.GOLD, Material.NETHERITE_PICKAXE,
                0.95, 1.30, 1.60,
                new SkillDef("지각 분쇄", "무력화 피해 1.6배 + 피해 경감 15% (+3)", 0, 1.0, 18.0, false, Material.IRON_PICKAXE),
                new SkillDef("철벽 돌진", "전방 6칸 돌진 + 카운터 충격 (+5)", 6, 1.3, 32.0, true, Material.SHIELD),
                new SkillDef("지진 강타", "주변 5.5칸 대지 강타 + 강한 무력화 (+6)", 9, 1.9, 44.0, false, Material.ANVIL),
                new SkillDef("불굴의 방벽", "파티 전원 보호막(+6 HP) + 보스 도발 (+7)", 16, 1.0, 26.0, false, Material.GOLDEN_CHESTPLATE),
                new SkillDef("지각 대붕괴", "반경 8칸 초거대 진동 + 무력화 폭발 (+8)", 30, 3.9, 85.0, true, Material.TNT)
        ),
        MAGE(
                "마법사", "삽", NamedTextColor.LIGHT_PURPLE, Material.DIAMOND_SHOVEL,
                1.15, 0.85, 1.0,
                new SkillDef("비전 마력", "스킬 피해 +15% · 평타 마법탄 (+3)", 0, 1.0, 8.0, false, Material.AMETHYST_SHARD),
                new SkillDef("차원 도약", "바라보는 방향 8칸 순간이동 (+5)", 7, 0.9, 10.0, false, Material.ENDER_PEARL),
                new SkillDef("화염구 폭발", "전방 14칸 화염 구체 폭발 (+6)", 8, 2.2, 20.0, true, Material.FIRE_CHARGE),
                new SkillDef("서리 고리", "주변 6칸 빙결 충격파 + 적 감속 (+7)", 13, 2.4, 26.0, false, Material.SNOWBALL),
                new SkillDef("메테오 스톰", "하늘에서 3연속 초대형 운석 낙하 (+8)", 28, 5.0, 48.0, false, Material.DRAGON_BREATH)
        ),
        REAPER(
                "사신", "괭이", NamedTextColor.DARK_PURPLE, Material.NETHERITE_HOE,
                1.14, 0.92, 0.95,
                new SkillDef("영혼 수확", "타격 시 출혈/위더 누적 + 치명 (+3)", 0, 1.0, 9.0, false, Material.WITHER_ROSE),
                new SkillDef("그림자 밟기", "적 배후/전방 8칸 그림자 이동 (+5)", 6, 1.2, 14.0, true, Material.ENDER_EYE),
                new SkillDef("사신의 낫", "전방 부채꼴 6칸 암흑 참격 (+6)", 8, 2.1, 18.0, true, Material.BLACK_DYE),
                new SkillDef("영혼 쇄도", "주변 영혼 폭발 + 자신 HP 회복 (+7)", 12, 2.5, 22.0, false, Material.SOUL_TORCH),
                new SkillDef("사신의 선고", "거대 암흑 낫 강하 + 극대화 치명타 (+8)", 27, 4.9, 40.0, false, Material.WITHER_SKELETON_SKULL)
        ),
        TIDAL_ORACLE(
                "해류술사", "낚싯대", NamedTextColor.BLUE, Material.FISHING_ROD,
                0.85, 1.15, 1.10,
                new SkillDef("해류의 가호", "평타 시 주변 아군 소량 치유 (+3)", 0, 1.0, 10.0, false, Material.HEART_OF_THE_SEA),
                new SkillDef("물결 도약", "수류 추진 7칸 이동 + 아군 신속 (+5)", 6, 1.0, 14.0, true, Material.PRISMARINE_SHARD),
                new SkillDef("치유의 파도", "반경 12칸 파티원 HP 30% 즉시 회복 (+6)", 10, 1.2, 16.0, false, Material.GLISTERING_MELON_SLICE),
                new SkillDef("심해 보호막", "파티 전원 보호막(+8 HP) + 피해-25% (+7)", 15, 1.0, 20.0, false, Material.TURTLE_SCUTE),
                new SkillDef("생명의 해류", "파티 전원 HP 65% 회복 + 적 수류 폭풍 (+8)", 28, 3.2, 36.0, false, Material.CONDUIT)
        );

        public final String label;
        public final String weaponHint;
        public final NamedTextColor color;
        public final Material icon;
        public final double dmgMult;
        public final double hpMult;
        public final double staggerMult;
        public final SkillDef passive;
        public final SkillDef mobility;
        public final SkillDef skill1;
        public final SkillDef skill2;
        public final SkillDef ultimate;

        RpgClass(String label, String weaponHint, NamedTextColor color, Material icon,
                 double dmgMult, double hpMult, double staggerMult,
                 SkillDef passive, SkillDef mobility, SkillDef skill1, SkillDef skill2, SkillDef ultimate) {
            this.label = label;
            this.weaponHint = weaponHint;
            this.color = color;
            this.icon = icon;
            this.dmgMult = dmgMult;
            this.hpMult = hpMult;
            this.staggerMult = staggerMult;
            this.passive = passive;
            this.mobility = mobility;
            this.skill1 = skill1;
            this.skill2 = skill2;
            this.ultimate = ultimate;
        }

        public SkillDef skillForHotbarSlot(int slot) {
            return switch (slot) {
                case 1 -> mobility;
                case 2 -> skill1;
                case 3 -> skill2;
                case 4 -> ultimate;
                default -> null;
            };
        }

        public int requiredEnhanceForSlot(int slot) {
            return switch (slot) {
                case 1 -> 5;
                case 2 -> 6;
                case 3 -> 7;
                case 4 -> 8;
                default -> 3;
            };
        }

        public static RpgClass fromMaterial(Material mat) {
            if (mat == null) return null;
            String n = mat.name();
            if (n.endsWith("_SWORD") || mat == Material.TRIDENT) return BLADEMASTER;
            if (n.endsWith("_AXE")) return BERSERKER;
            if (mat == Material.BOW || mat == Material.CROSSBOW) return ARCHER;
            if (n.endsWith("_PICKAXE") || mat == Material.MACE) return BREAKER;
            if (n.endsWith("_SHOVEL")) return MAGE;
            if (n.endsWith("_HOE")) return REAPER;
            if (mat == Material.FISHING_ROD) return TIDAL_ORACLE;
            return null;
        }
    }

    public record SkillDef(
            String name,
            String desc,
            int cooldownSec,
            double damageScale,
            double staggerPower,
            boolean canCounter,
            Material icon
    ) {}

    public enum StatType {
        STR("공격력", "던전 스킬 및 평타 피해 +3%/포인트", Material.IRON_SWORD, NamedTextColor.RED),
        AGI("민첩", "치명타 확률 +1.5% · 이속 +1%/포인트", Material.FEATHER, NamedTextColor.AQUA),
        VIT("체력", "던전 최대 체력 +1.5 HP/포인트", Material.GOLDEN_APPLE, NamedTextColor.GREEN),
        HASTE("가속", "스킬 쿨타임 -2% · 공속 +1.5%/포인트", Material.CLOCK, NamedTextColor.GOLD);

        public final String label;
        public final String desc;
        public final Material icon;
        public final NamedTextColor color;

        StatType(String label, String desc, Material icon, NamedTextColor color) {
            this.label = label;
            this.desc = desc;
            this.icon = icon;
            this.color = color;
        }
    }

    public enum MidBossBuff {
        ONSLAUGHT("맹공의 축복", "최종 보스전 모든 피해 +22%", Material.BLAZE_POWDER, NamedTextColor.RED),
        FORTRESS("철벽의 축복", "최종 보스전 받는 피해 -22% · 최대체력 +6", Material.SHIELD, NamedTextColor.AQUA),
        TEMPEST("질풍의 축복", "스킬 쿨타임 -25% · 이동속도 +15%", Material.FEATHER, NamedTextColor.YELLOW);

        public final String label;
        public final String desc;
        public final Material icon;
        public final NamedTextColor color;

        MidBossBuff(String label, String desc, Material icon, NamedTextColor color) {
            this.label = label;
            this.desc = desc;
            this.icon = icon;
            this.color = color;
        }

        public static List<MidBossBuff> all() {
            return Arrays.asList(values());
        }
    }
}
