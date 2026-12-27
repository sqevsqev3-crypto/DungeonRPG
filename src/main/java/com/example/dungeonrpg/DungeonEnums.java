package com.example.dungeonrpg;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;

import java.util.Arrays;
import java.util.List;

/**
 * DungeonRPG v1.1 핵심 도메인 열거형:
 * - 8대 보스 던전 (거미 완전 제외 · T5~T8 고티어 초대형 웅장 아레나)
 * - 4단계 난이도 (골드 중심 보상 + 뽑기권 과잉 방지 + 전설/신화 랜덤권)
 * - 무기별 순수 전용 직업 분리 (검=검사 / 삼지창=창술사 / 도끼=광전사 / 활·쇠뇌=궁수 / 곡괭이=파쇄자 / 철퇴=파괴자 / 삽=마법사 / 괭이=사신 / 낚싯대=해류술사)
 * - 커스텀 리소스팩 RPG 스킬 아이콘(customforge:skill_*) 매핑
 */
public final class DungeonEnums {

    private DungeonEnums() {}

    public enum DungeonTier {
        ANCIENT_GROVE(
                1, "ancient_grove", "고대 숲의 성역", "태고의 수호자 · 실바누스",
                "이끼 낀 거목 회랑과 고대 세계수의 심장부",
                Material.OAK_SAPLING, NamedTextColor.GREEN,
                180, 24, 4, 950.0, 7.5, 110.0, 4_500L, 18000L
        ),
        SUNLIT_TOMB(
                2, "sunlit_tomb", "태양 사막의 피라미드", "황금 파라오 · 아누비스",
                "사암 오벨리스크와 모래 폭풍이 휘몰아치는 황금 석실",
                Material.SANDSTONE, NamedTextColor.YELLOW,
                185, 26, 5, 1400.0, 9.0, 140.0, 7_000L, 6000L
        ),
        ABYSSAL_SANCTUM(
                3, "abyssal_sanctum", "심해의 프리즈머린 신전", "심해의 군주 · 레비아탄 아바타",
                "바다 랜턴이 일렁이는 수중 대성당과 소용돌이 제단",
                Material.PRISMARINE_CRYSTALS, NamedTextColor.AQUA,
                190, 28, 6, 1950.0, 10.5, 170.0, 10_000L, 14000L
        ),
        FROSTPEAK_CITADEL(
                4, "frostpeak_citadel", "만년설의 빙결 요새", "빙결 군주 · 보레아스",
                "빙하 다리를 건너 도달하는 얼어붙은 설산 성채",
                Material.PACKED_ICE, NamedTextColor.WHITE,
                195, 30, 7, 2600.0, 12.0, 200.0, 14_000L, 13500L
        ),
        SOUL_CATACOMB(
                5, "soul_catacomb", "영혼의 지하 대성당", "영혼의 해골 거신 · 스켈레톤 콜로서스",
                "푸른 영혼 랜턴과 높이 38칸 고딕 아치가 솟은 지하 성당",
                Material.SOUL_LANTERN, NamedTextColor.DARK_AQUA,
                200, 38, 8, 3600.0, 14.5, 250.0, 20_000L, 18000L
        ),
        DIVINITY_GATE(
                6, "divinity_gate", "신성의 황금 지옥문", "약속된 황금 패왕 · 라단",
                "용암 협곡 너머 하늘로 갈라진 거대 석문과 황금 빛기둥의 대전장",
                Material.GILDED_BLACKSTONE, NamedTextColor.GOLD,
                210, 46, 9, 5000.0, 17.5, 300.0, 28_000L, 23200L
        ),
        PHANTOM_CITADEL(
                7, "phantom_citadel", "몽환의 심연 성채", "몽환의 심연 여제 · 아브렐슈드",
                "보랏빛 허공 위에 부서진 흑요석 기둥과 차원 아치가 떠 있는 성채",
                Material.AMETHYST_CLUSTER, NamedTextColor.LIGHT_PURPLE,
                215, 48, 10, 6800.0, 20.5, 360.0, 38_000L, 18000L
        ),
        ASTRAL_SANCTUARY(
                8, "astral_sanctuary", "성좌의 천공 대성전", "성좌의 창세 천룡 · 아스트랄 드래곤",
                "끝없는 별하늘 위 백수정 제단과 3중 성좌 고리가 회전하는 신화 전당",
                Material.NETHER_STAR, NamedTextColor.BLUE,
                220, 54, 10, 9200.0, 24.0, 440.0, 52_000L, 18000L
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
        // 골드 중심의 체감 좋은 보상 + 뽑기권은 1~3장으로 절제!
        NORMAL("보통", NamedTextColor.GREEN, Material.LIME_CONCRETE, 1.0, 1.0, 1.0, 1, 2, 0.0, 0.0, 0.0),
        HARD("어려움", NamedTextColor.AQUA, Material.LIGHT_BLUE_CONCRETE, 1.55, 1.25, 1.65, 1, 3, 0.14, 0.0, 0.25),
        HELL("지옥", NamedTextColor.RED, Material.RED_CONCRETE, 2.35, 1.60, 2.50, 2, 4, 0.38, 0.10, 0.55),
        MYTHIC("신화", NamedTextColor.LIGHT_PURPLE, Material.PURPLE_CONCRETE, 3.40, 2.00, 3.80, 3, 5, 0.72, 0.28, 1.00);

        public final String label;
        public final NamedTextColor color;
        public final Material icon;
        public final double hpMult;
        public final double atkMult;
        public final double goldMult;
        public final int gachaTickets;
        public final int elixirReward;
        public final double legTicketChance;
        public final double mythTicketChance;
        public final double protectChance;

        Difficulty(String label, NamedTextColor color, Material icon,
                   double hpMult, double atkMult, double goldMult,
                   int gachaTickets, int elixirReward,
                   double legTicketChance, double mythTicketChance, double protectChance) {
            this.label = label;
            this.color = color;
            this.icon = icon;
            this.hpMult = hpMult;
            this.atkMult = atkMult;
            this.goldMult = goldMult;
            this.gachaTickets = gachaTickets;
            this.elixirReward = elixirReward;
            this.legTicketChance = legTicketChance;
            this.mythTicketChance = mythTicketChance;
            this.protectChance = protectChance;
        }

        public Difficulty next() {
            Difficulty[] v = values();
            return v[(ordinal() + 1) % v.length];
        }
    }

    public enum RpgClass {
        BLADEMASTER(
                "검사", "검", NamedTextColor.AQUA, Material.DIAMOND_SWORD,
                1.05, 1.0, 1.0,
                new SkillDef("연환 참격", "평타 3타마다 X자 화염 검기 폭발 (+3)", 0, 1.0, 9.0, false, Material.IRON_SWORD, "skill_slash"),
                new SkillDef("질풍 일섬", "잔상 돌진 + 경로 고속 베기 & 충격파 (+5)", 5, 1.5, 16.0, true, Material.FEATHER, "skill_dash"),
                new SkillDef("파천 검기파", "3D 거대 검기 파동이 전방 14칸을 가름 (+6)", 8, 2.2, 22.0, true, Material.LIGHT_BLUE_DYE, "skill_slash"),
                new SkillDef("천풍 검무", "4연속 고속 X자 난무 + 검풍 회오리 (+7)", 12, 2.8, 28.0, false, Material.NETHER_STAR, "skill_whirl"),
                new SkillDef("천검 강림", "하늘에서 3D 초대형 황금 천검 5자루 낙하 폭격 (+8)", 26, 5.2, 48.0, false, Material.BEACON, "skill_ult")
        ),
        LANCER(
                "창술사", "삼지창", NamedTextColor.DARK_AQUA, Material.TRIDENT,
                1.08, 1.02, 1.15,
                new SkillDef("관통 연격", "평타 3타마다 전방 관통 성창 찌르기 (+3)", 0, 1.0, 11.0, false, Material.TRIDENT, "skill_slash"),
                new SkillDef("유성 돌진", "초고속 직선 관통 돌진 + 카운터 (+5)", 5, 1.6, 18.0, true, Material.FEATHER, "skill_dash"),
                new SkillDef("청룡 창파", "3D 거대 창기 파동이 전방 16칸 관통 (+6)", 8, 2.3, 24.0, true, Material.PRISMARINE_SHARD, "skill_slash"),
                new SkillDef("선풍 창무", "4연속 광속 찌르기 + 회전 파동 (+7)", 12, 2.9, 30.0, false, Material.HEART_OF_THE_SEA, "skill_whirl"),
                new SkillDef("성창 심판", "하늘에서 3D 성창 5자루 수직 강하 & 낙뢰 폭발 (+8)", 26, 5.3, 52.0, false, Material.END_ROD, "skill_ult")
        ),
        BERSERKER(
                "광전사", "도끼", NamedTextColor.RED, Material.NETHERITE_AXE,
                1.14, 1.10, 1.20,
                new SkillDef("분노의 강타", "잃은 체력 비례 피해 증가 + 3타 혈염 베기 (+3)", 0, 1.0, 12.0, false, Material.IRON_AXE, "skill_slash"),
                new SkillDef("피의 도약", "전방 고속 도약 후 지면 분쇄 착지 (+5)", 6, 1.7, 24.0, true, Material.RABBIT_FOOT, "skill_dash"),
                new SkillDef("혈풍 대선풍", "4연속 광역 혈염 회전 참격 + 흡혈 (+6)", 9, 2.4, 28.0, false, Material.RED_DYE, "skill_whirl"),
                new SkillDef("전장의 포효", "파티 공격력 +20%(8초) + 지면 충격파 (+7)", 14, 1.8, 34.0, true, Material.GOAT_HORN, "skill_roar"),
                new SkillDef("대격변 파쇄", "3D 거대 화염 도끼 강하 + 초거대 용암 대폭발 (+8)", 28, 5.6, 62.0, false, Material.MAGMA_CREAM, "skill_ult")
        ),
        ARCHER(
                "궁수", "활 / 쇠뇌", NamedTextColor.GREEN, Material.BOW,
                1.10, 0.90, 0.90,
                new SkillDef("매의 눈", "원거리 치명 +15% + 3타 성광 관통시 (+3)", 0, 1.0, 7.0, false, Material.ARROW, "skill_arrow"),
                new SkillDef("질풍 회피", "후방 고속 도약 + 신속 II & 잔상 (+5)", 5, 1.1, 12.0, false, Material.WIND_CHARGE, "skill_dash"),
                new SkillDef("관통 성광시", "직선 18칸 초대형 성광 레이저 관통 (+6)", 8, 2.3, 18.0, true, Material.SPECTRAL_ARROW, "skill_arrow"),
                new SkillDef("폭풍 화살비", "전방 범위 4연속 폭풍 화살 낙하 폭격 (+7)", 12, 2.9, 24.0, false, Material.TIPPED_ARROW, "skill_whirl"),
                new SkillDef("별빛 대심판", "하늘에서 초대형 성광 화살 기둥 5연쇄 폭격 (+8)", 25, 5.4, 42.0, true, Material.END_ROD, "skill_ult")
        ),
        BREAKER(
                "파쇄자", "곡괭이", NamedTextColor.GOLD, Material.NETHERITE_PICKAXE,
                0.98, 1.30, 1.60,
                new SkillDef("지각 분쇄", "무력화 피해 1.6배 + 피해 경감 15% (+3)", 0, 1.0, 18.0, false, Material.IRON_PICKAXE, "skill_smash"),
                new SkillDef("철벽 돌진", "전방 고속 돌진 + 카운터 충격파 (+5)", 5, 1.5, 34.0, true, Material.SHIELD, "skill_dash"),
                new SkillDef("지진 강타", "전방 대지 균열 + 3연속 암석 분출 (+6)", 8, 2.2, 48.0, false, Material.ANVIL, "skill_smash"),
                new SkillDef("불굴의 방벽", "파티 전원 보호막(+6 HP) + 4연속 충격파 (+7)", 14, 1.6, 36.0, false, Material.GOLDEN_CHESTPLATE, "skill_shield"),
                new SkillDef("지각 대붕괴", "반경 9칸 초거대 대지 붕괴 + 무력화 폭발 (+8)", 28, 4.6, 95.0, true, Material.TNT, "skill_ult")
        ),
        CRUSHER(
                "파괴자", "철퇴", NamedTextColor.YELLOW, Material.MACE,
                1.04, 1.25, 1.65,
                new SkillDef("중력 강타", "무력화 1.65배 + 3타 대지 진동 (+3)", 0, 1.0, 19.0, false, Material.MACE, "skill_smash"),
                new SkillDef("천둥 도약", "공중 도약 후 낙하 충격파 + 카운터 (+5)", 6, 1.6, 36.0, true, Material.WIND_CHARGE, "skill_dash"),
                new SkillDef("파멸의 망치", "전방 3연속 중력 파쇄 충격파 (+6)", 9, 2.4, 52.0, true, Material.ANVIL, "skill_smash"),
                new SkillDef("타이탄 결계", "파티 전원 보호막(+6 HP) + 적 감속 충격 (+7)", 15, 1.7, 38.0, false, Material.GOLDEN_CHESTPLATE, "skill_shield"),
                new SkillDef("신벌 강타", "하늘에서 거대 황금 철퇴 낙하 + 대지 파열 (+8)", 28, 5.0, 100.0, true, Material.BEACON, "skill_ult")
        ),
        MAGE(
                "마법사", "삽", NamedTextColor.LIGHT_PURPLE, Material.DIAMOND_SHOVEL,
                1.15, 0.85, 1.0,
                new SkillDef("비전 마력", "스킬 피해 +15% · 3타 비전 폭발 (+3)", 0, 1.0, 9.0, false, Material.AMETHYST_SHARD, "skill_meteor"),
                new SkillDef("차원 도약", "전방 9칸 순간이동 + 출발/도착 비전 폭발 (+5)", 6, 1.4, 14.0, false, Material.ENDER_PEARL, "skill_dash"),
                new SkillDef("성염 구체", "3D 거대 화염구가 전방 16칸 비행 후 대폭발 (+6)", 8, 2.5, 24.0, true, Material.FIRE_CHARGE, "skill_meteor"),
                new SkillDef("절대영도 고리", "주변 7칸 4연속 빙결 서리 폭풍 (+7)", 12, 2.8, 30.0, false, Material.SNOWBALL, "skill_whirl"),
                new SkillDef("메테오 스톰", "하늘에서 초대형 화염 운석 5연속 강하 대폭발 (+8)", 26, 5.6, 55.0, false, Material.DRAGON_BREATH, "skill_ult")
        ),
        REAPER(
                "사신", "괭이", NamedTextColor.DARK_PURPLE, Material.NETHERITE_HOE,
                1.14, 0.92, 0.98,
                new SkillDef("영혼 수확", "타격 시 출혈/위더 + 3타 암흑 낫 베기 (+3)", 0, 1.0, 10.0, false, Material.WITHER_ROSE, "skill_scythe"),
                new SkillDef("그림자 밟기", "적 전방/배후 9칸 순간이동 + 암흑 일섬 (+5)", 5, 1.5, 16.0, true, Material.ENDER_EYE, "skill_dash"),
                new SkillDef("사신의 낫", "3D 거대 암흑 낫 파동 전방 14칸 발사 (+6)", 8, 2.4, 22.0, true, Material.BLACK_DYE, "skill_scythe"),
                new SkillDef("영혼 쇄도", "4연속 영혼 폭발 + 자신 HP 회복 (+7)", 12, 2.8, 26.0, false, Material.SOUL_TORCH, "skill_whirl"),
                new SkillDef("사신의 선고", "하늘에서 초대형 영혼 낫 5자루 강하 + 심연 폭발 (+8)", 26, 5.5, 48.0, false, Material.WITHER_SKELETON_SKULL, "skill_ult")
        ),
        TIDAL_ORACLE(
                "해류술사", "낚싯대", NamedTextColor.BLUE, Material.FISHING_ROD,
                0.88, 1.15, 1.15,
                new SkillDef("해류의 가호", "평타 3타마다 주변 아군 회복 + 수류탄 (+3)", 0, 1.0, 10.0, false, Material.HEART_OF_THE_SEA, "skill_heal"),
                new SkillDef("물결 도약", "수류 추진 고속 이동 + 아군 신속 II (+5)", 5, 1.2, 16.0, true, Material.PRISMARINE_SHARD, "skill_dash"),
                new SkillDef("치유의 파도", "반경 14칸 파티원 HP 35% 즉시 회복 + 수류 폭발 (+6)", 9, 1.6, 20.0, false, Material.GLISTERING_MELON_SLICE, "skill_heal"),
                new SkillDef("심해 보호막", "파티 전원 보호막(+8 HP) + 피해 -25% (+7)", 14, 1.4, 24.0, false, Material.TURTLE_SCUTE, "skill_shield"),
                new SkillDef("생명의 해류", "파티 HP 70% 대치유 + 하늘에서 5중 해일 폭풍 (+8)", 26, 4.0, 44.0, false, Material.CONDUIT, "skill_ult")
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
            if (n.endsWith("_SWORD")) return BLADEMASTER;
            if (mat == Material.TRIDENT) return LANCER;
            if (n.endsWith("_AXE")) return BERSERKER;
            if (mat == Material.BOW || mat == Material.CROSSBOW) return ARCHER;
            if (n.endsWith("_PICKAXE")) return BREAKER;
            if (mat == Material.MACE) return CRUSHER;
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
            Material icon,
            String skillModelId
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
