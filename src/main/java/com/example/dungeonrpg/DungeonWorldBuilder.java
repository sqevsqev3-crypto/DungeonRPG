package com.example.dungeonrpg;

import com.example.dungeonrpg.DungeonEnums.DungeonTier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * 전용 보이드 월드(dungeon_world) 생성 및 8대 던전 입체 프로시저럴 건축 엔진 (v1.1 리마스터).
 * - 단순 체커보드 바닥 완전 폐기 → 동심원 마법진 바닥 + 2단 원형 극장 벽면 + 샹들리에 + 부유 3D 봉인석 크리스탈!
 * - 버프 제단: 촌스러운 금블록 정사각형 폐기 → 테마 수정 성소 제단 + 공중 회전 3D 성물 + 홀로그램 안내!
 * - 고티어 T5~T8: 초대형 38~54칸 고딕 대성당 · 분열 신성의 문 · 부유 흑요석 성채 · 3중 회전 성좌 고리!
 */
public final class DungeonWorldBuilder {

    public record ArenaLayout(
            Location spawnPoint,
            List<Location> sealLocations,
            Location midBossCenter,
            Location midGatePos,
            Location buffAltarPos,
            Location finalBossCenter,
            Location finalArenaEntry,
            int finalRadius
    ) {}

    private final DungeonRPGPlugin plugin;
    private World dungeonWorld;

    public DungeonWorldBuilder(DungeonRPGPlugin plugin) {
        this.plugin = plugin;
    }

    public World ensureDungeonWorld(String worldName) {
        if (dungeonWorld != null) return dungeonWorld;
        World existing = Bukkit.getWorld(worldName);
        if (existing != null) {
            configureWorld(existing);
            dungeonWorld = existing;
            return existing;
        }
        WorldCreator creator = new WorldCreator(worldName);
        creator.environment(World.Environment.NORMAL);
        creator.type(WorldType.FLAT);
        creator.generateStructures(false);
        creator.generator(new VoidChunkGenerator());
        World created = creator.createWorld();
        if (created != null) {
            configureWorld(created);
            dungeonWorld = created;
        }
        return dungeonWorld;
    }

    private void configureWorld(World w) {
        w.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        w.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        w.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        w.setGameRule(GameRule.KEEP_INVENTORY, true);
        w.setGameRule(GameRule.MOB_GRIEFING, false);
        w.setGameRule(GameRule.FALL_DAMAGE, false);
        w.setStorm(false);
        w.setThundering(false);
        w.setTime(18000L);
    }

    public ArenaLayout buildInstance(World w, DungeonTier tier, int instanceIndex) {
        int baseX = instanceIndex * 512;
        int baseY = 64;
        int baseZ = 0;

        // 0순위: plugins/DungeonRPG/schematics/tierX.schem 고퀄리티 건축 스키매틱 맵이 있으면 자동 소환!
        java.io.File schemFile = plugin.getSchematicFileForTier(tier);
        if (schemFile != null && plugin.getSchematicBridge().isAvailable()) {
            Location pasteOrigin = new Location(w, baseX, baseY, baseZ);
            if (plugin.getSchematicBridge().pasteSchematic(schemFile, pasteOrigin)) {
                double[] spOff = plugin.getSchematicOffset(tier, "spawn", new double[]{0, 2, -26});
                double[] midOff = plugin.getSchematicOffset(tier, "midboss", new double[]{0, 2, -6});
                double[] bossOff = plugin.getSchematicOffset(tier, "finalboss", new double[]{0, 2, 18});

                Location spawn = new Location(w, baseX + spOff[0] + 0.5, baseY + spOff[1], baseZ + spOff[2] + 0.5, 0f, 0f);
                Location midBoss = new Location(w, baseX + midOff[0] + 0.5, baseY + midOff[1], baseZ + midOff[2] + 0.5, 180f, 0f);
                Location finalBoss = new Location(w, baseX + bossOff[0] + 0.5, baseY + bossOff[1], baseZ + bossOff[2] + 0.5, 180f, 0f);
                Location buffAltar = midBoss.clone().add(0, 0, 6);
                Location midGate = midBoss.clone().add(0, 0, 10);
                List<Location> seals = List.of(
                        spawn.clone().add(-6, 1.5, 8),
                        spawn.clone().add(0, 1.5, 11),
                        spawn.clone().add(6, 1.5, 8)
                );
                return new ArenaLayout(spawn, seals, midBoss, midGate, buffAltar, finalBoss, spawn.clone(), 36);
            }
        }

        Palette pal = paletteFor(tier);
        boolean openSky = tier.tier >= 6;

        // -----------------------------------------------------------------
        // 1구역: 입체 모험 회랑 (Z = 0 .. 72, 폭 17칸 + 측면 크리스탈/화로 알코브 + 매달린 샹들리에)
        // -----------------------------------------------------------------
        int corrLen = 72;
        int corrHalfW = 8;
        int corrH = openSky ? 18 : 13;

        buildGrandArch(w, baseX, baseY, baseZ - 1, corrHalfW + 2, corrH + 4, pal);

        for (int z = -4; z <= corrLen; z++) {
            for (int x = -corrHalfW; x <= corrHalfW; x++) {
                int ax = Math.abs(x);
                boolean border = ax == corrHalfW;
                boolean innerTrim = ax == corrHalfW - 1;
                Material floorMat;
                if (border) floorMat = pal.pillar;
                else if (ax <= 1) floorMat = pal.carpet;
                else if (ax == 2) floorMat = pal.accent;
                else if (innerTrim && z % 4 == 0) floorMat = pal.light;
                else floorMat = (z % 6 == 0) ? pal.accent : pal.floorA;

                set(w, baseX + x, baseY - 1, baseZ + z, floorMat);
                set(w, baseX + x, baseY - 2, baseZ + z, pal.subFloor);

                for (int y = 0; y <= corrH; y++) {
                    if (border) {
                        if (!openSky) {
                            set(w, baseX + x, baseY + y, baseZ + z, (y <= 1 || y == corrH) ? pal.pillar : pal.wall);
                        } else if (y <= 2) {
                            set(w, baseX + x, baseY + y, baseZ + z, y == 2 ? pal.accent : pal.pillar);
                        } else {
                            set(w, baseX + x, baseY + y, baseZ + z, Material.AIR);
                        }
                    } else if (!openSky && y == corrH) {
                        set(w, baseX + x, baseY + y, baseZ + z, pal.roof);
                    } else {
                        set(w, baseX + x, baseY + y, baseZ + z, Material.AIR);
                    }
                }
            }
            // 10블록마다 거대 아치 + 측면 석주 + 샹들리에!
            if (z > 4 && z < corrLen - 4 && z % 10 == 0) {
                buildGrandArch(w, baseX, baseY, baseZ + z, corrHalfW, openSky ? 15 : corrH, pal);
                // 측면 화로/수정 장식 알코브
                for (int side : new int[]{-1, 1}) {
                    int sx = baseX + side * (corrHalfW - 1);
                    set(w, sx, baseY, baseZ + z, pal.pillar);
                    set(w, sx, baseY + 1, baseZ + z, pal.light);
                }
                // 천장 매달린 샹들리에
                int topY = openSky ? baseY + 14 : baseY + corrH - 1;
                set(w, baseX, topY, baseZ + z, Material.IRON_BARS);
                set(w, baseX, topY - 1, baseZ + z, Material.IRON_BARS);
                set(w, baseX, topY - 2, baseZ + z, pal.light);
            }
        }

        // 봉인석 3개 (입체 수정 제단, Z = 20, 42, 62)
        List<Location> seals = new ArrayList<>();
        int[] sealZs = {20, 42, 62};
        for (int sz : sealZs) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) <= 2) {
                        set(w, baseX + dx, baseY - 1, baseZ + sz + dz, pal.accent);
                    }
                }
            }
            set(w, baseX, baseY, baseZ + sz, pal.pillar);
            set(w, baseX, baseY + 1, baseZ + sz, pal.light);
            seals.add(new Location(w, baseX + 0.5, baseY + 2.2, baseZ + sz + 0.5));
        }

        // -----------------------------------------------------------------
        // 2구역: 입체 원형 극장 중간보스 돔 (중심 Z = 98, 반지름 21칸)
        // -----------------------------------------------------------------
        int midCenterZ = 98;
        int midR = 21;
        int midH = openSky ? 26 : 20;
        buildRitualCircularArena(w, baseX, baseY, baseZ + midCenterZ, midR, midH, pal, openSky);
        buildBridge(w, baseX, baseY, baseZ + corrLen, baseZ + midCenterZ - midR + 2, 5, pal);

        // 2구역 4방위 웅장한 코너 오벨리스크 + 화로!
        for (int i = 0; i < 4; i++) {
            double ang = i * Math.PI / 2.0 + Math.PI / 4.0;
            int px = baseX + (int) Math.round(Math.cos(ang) * (midR - 4));
            int pz = baseZ + midCenterZ + (int) Math.round(Math.sin(ang) * (midR - 4));
            for (int y = 0; y <= 10; y++) {
                set(w, px, baseY + y, pz, y == 10 ? pal.light : (y % 3 == 0 ? pal.accent : pal.pillar));
            }
        }

        // 2구역→3구역 차단 관문 (Z = midCenterZ + midR + 2)
        int gateZ = midCenterZ + midR + 2;
        Location midGateLoc = new Location(w, baseX + 0.5, baseY + 1.0, baseZ + gateZ + 0.5);
        buildGateWall(w, baseX, baseY, baseZ + gateZ, 5, 10, pal.gateClosed);
        buildGrandArch(w, baseX, baseY, baseZ + gateZ, 7, 14, pal);

        Location buffAltarLoc = new Location(w, baseX + 0.5, baseY + 1.0, baseZ + midCenterZ + midR - 6 + 0.5);

        // -----------------------------------------------------------------
        // 3구역: 최종 보스 대성전 (고티어 T5~T8일수록 압도적으로 웅장!)
        // -----------------------------------------------------------------
        int finalR = switch (tier.tier) {
            case 8 -> 40;
            case 6, 7 -> 36;
            case 5 -> 34;
            default -> 28;
        };
        int finalCenterZ = gateZ + 22 + finalR;
        buildBridge(w, baseX, baseY, baseZ + gateZ + 1, baseZ + finalCenterZ - finalR + 3, 6, pal);

        switch (tier) {
            case SOUL_CATACOMB -> buildTier5SoulCathedral(w, baseX, baseY, baseZ + finalCenterZ, finalR, pal);
            case DIVINITY_GATE -> buildTier6DivinityGate(w, baseX, baseY, baseZ + finalCenterZ, finalR, pal);
            case PHANTOM_CITADEL -> buildTier7PhantomCitadel(w, baseX, baseY, baseZ + finalCenterZ, finalR, pal);
            case ASTRAL_SANCTUARY -> buildTier8AstralSanctuary(w, baseX, baseY, baseZ + finalCenterZ, finalR, pal);
            default -> buildStandardFinalSanctuary(w, baseX, baseY, baseZ + finalCenterZ, finalR, tier, pal);
        }

        Location spawn = new Location(w, baseX + 0.5, baseY + 1.0, baseZ + 2.5, 0f, 0f);
        Location midBoss = new Location(w, baseX + 0.5, baseY + 1.0, baseZ + midCenterZ + 0.5, 180f, 0f);
        Location finalEntry = new Location(w, baseX + 0.5, baseY + 1.0, baseZ + finalCenterZ - finalR + 8.5, 0f, 0f);
        // 최종 보스는 입장 지점 앞 16블록 정면에 위압적으로 강림! (항상 시야/시뮬레이션 거리 안!)
        Location finalBoss = new Location(w, baseX + 0.5, baseY + 1.0, baseZ + finalCenterZ + 4.5, 180f, 0f);

        return new ArenaLayout(spawn, seals, midBoss, midGateLoc, buffAltarLoc, finalBoss, finalEntry, finalR);
    }

    public void openBossGate(Location gateLoc) {
        World w = gateLoc.getWorld();
        if (w == null) return;
        int cx = gateLoc.getBlockX();
        int cy = gateLoc.getBlockY() - 1;
        int cz = gateLoc.getBlockZ();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dy = 0; dy <= 10; dy++) {
                set(w, cx + dx, cy + dy, cz, Material.AIR);
            }
        }
    }

    /**
     * 촌스러운 금블록 정사각형 폐기! 테마 크리스탈 성소 제단 + 공중 회전 성물 + 홀로그램 안내!
     */
    public List<Display> buildBuffAltar(Location altarLoc, DungeonTier tier) {
        List<Display> displays = new ArrayList<>();
        World w = altarLoc.getWorld();
        if (w == null) return displays;
        Palette pal = paletteFor(tier);
        int cx = altarLoc.getBlockX();
        int cy = altarLoc.getBlockY() - 1;
        int cz = altarLoc.getBlockZ();

        // 8각 단차 크리스탈 제단
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int dist = Math.abs(dx) + Math.abs(dz);
                if (dist <= 3) {
                    set(w, cx + dx, cy, cz + dz, dist == 0 ? pal.light : (dist <= 1 ? pal.accent : pal.pillar));
                }
            }
        }
        set(w, cx, cy + 1, cz, pal.accent);
        // 공중 회전 성물 ItemDisplay
        ItemDisplay relic = w.spawn(altarLoc.clone().add(0, 1.8, 0), ItemDisplay.class, d -> {
            d.setItemStack(new ItemStack(tier.icon));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setBillboard(Display.Billboard.CENTER);
            d.setTransformation(new Transformation(
                    new Vector3f(0, 0, 0), new AxisAngle4f(0, 0, 1, 0),
                    new Vector3f(1.5f, 1.5f, 1.5f), new AxisAngle4f(0, 0, 1, 0)
            ));
        });
        displays.add(relic);

        TextDisplay holo = w.spawn(altarLoc.clone().add(0, 3.0, 0), TextDisplay.class, td -> {
            td.text(Component.text("✦ 축복 성소 제단 ✦\n", NamedTextColor.GOLD, TextDecoration.BOLD)
                    .append(Component.text("우클릭하여 3택1 축복 선택 & 최종 보스전 즉시 진입!", NamedTextColor.AQUA)));
            td.setBillboard(Display.Billboard.CENTER);
            td.setSeeThrough(true);
            td.setBrightness(new Display.Brightness(15, 15));
        });
        displays.add(holo);
        return displays;
    }

    // -------------------------------------------------------------------------
    // T1~T4 표준 최종 보스 성전
    // -------------------------------------------------------------------------
    private void buildStandardFinalSanctuary(World w, int cx, int cy, int cz, int r, DungeonTier tier, Palette pal) {
        int h = tier.ceilingHeight;
        buildRitualCircularArena(w, cx, cy, cz, r, h, pal, false);
        // 시안 Bottom-Right 반영: 백수정 원형 열주 신전 기둥 24개 + 상단 링 + 부유 수정 오벨리스크 4기!
        for (int i = 0; i < 24; i++) {
            double ang = i * Math.PI * 2.0 / 24.0;
            int rx = cx + (int) Math.round(Math.cos(ang) * (r - 1));
            int rz = cz + (int) Math.round(Math.sin(ang) * (r - 1));
            if (Math.abs(rx - cx) <= 6 && rz < cz) continue; // 남쪽 입구 개방
            for (int y = 0; y <= 11; y++) {
                set(w, rx, cy + y, rz, (y == 0 || y == 11) ? Material.QUARTZ_BLOCK : Material.QUARTZ_PILLAR);
            }
            if (i % 6 == 0) {
                // 뾰족 첨탑
                for (int y = 12; y <= 19; y++) {
                    set(w, rx, cy + y, rz, y >= 17 ? Material.SEA_LANTERN : Material.QUARTZ_BLOCK);
                }
            }
        }
        for (int a = 0; a < 360; a += 3) {
            double rad = Math.toRadians(a);
            int rx = cx + (int) Math.round(Math.cos(rad) * (r - 1));
            int rz = cz + (int) Math.round(Math.sin(rad) * (r - 1));
            if (Math.abs(rx - cx) <= 6 && rz < cz) continue;
            set(w, rx, cy + 11, rz, Material.QUARTZ_BLOCK);
        }
        // 외곽 공중 부유 수정 오벨리스크 4기!
        for (int i = 0; i < 4; i++) {
            double ang = i * Math.PI / 2.0 + Math.PI / 4.0;
            int ox = cx + (int) Math.round(Math.cos(ang) * (r + 8));
            int oz = cz + (int) Math.round(Math.sin(ang) * (r + 8));
            for (int y = 8; y <= 24; y++) {
                int w2 = (y >= 12 && y <= 20) ? 1 : 0;
                for (int dx = -w2; dx <= w2; dx++) {
                    for (int dz = -w2; dz <= w2; dz++) {
                        set(w, ox + dx, cy + y, oz + dz, (dx == 0 && dz == 0) ? Material.SEA_LANTERN : Material.LIGHT_BLUE_STAINED_GLASS);
                    }
                }
            }
        }
        for (int i = 0; i < 8; i++) {
            double ang = i * Math.PI / 4.0;
            int px = cx + (int) Math.round(Math.cos(ang) * (r - 5));
            int pz = cz + (int) Math.round(Math.sin(ang) * (r - 5));
            for (int y = 0; y < h; y++) {
                set(w, px, cy + y, pz, pal.pillar);
                if (y == 4 || y == h - 4) set(w, px, cy + y, pz, pal.light);
            }
        }
        if (tier == DungeonTier.ANCIENT_GROVE) {
            for (int y = 0; y < h; y++) {
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        if (dx * dx + dz * dz <= 5) set(w, cx + dx, cy + y, cz + r - 4 + dz, Material.DARK_OAK_LOG);
                    }
                }
            }
            for (int dx = -12; dx <= 12; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    if (dx * dx + dz * dz <= 120) set(w, cx + dx, cy + h - 3, cz + r - 8 + dz, Material.AZALEA_LEAVES);
                }
            }
        } else if (tier == DungeonTier.SUNLIT_TOMB) {
            int[][] obs = {{-14, 10}, {14, 10}, {-14, -10}, {14, -10}};
            for (int[] o : obs) {
                for (int y = 0; y < 16; y++) set(w, cx + o[0], cy + y, cz + o[1], y == 15 ? Material.GOLD_BLOCK : Material.CHISELED_SANDSTONE);
            }
        } else if (tier == DungeonTier.ABYSSAL_SANCTUM) {
            for (int a = 0; a < 360; a += 15) {
                double rad = Math.toRadians(a);
                set(w, cx + (int) Math.round(Math.cos(rad) * 16), cy + h - 2, cz + (int) Math.round(Math.sin(rad) * 16), Material.SEA_LANTERN);
            }
        } else if (tier == DungeonTier.FROSTPEAK_CITADEL) {
            for (int i = 0; i < 6; i++) {
                double ang = i * Math.PI / 3.0;
                int sx = cx + (int) Math.round(Math.cos(ang) * (r - 7));
                int sz = cz + (int) Math.round(Math.sin(ang) * (r - 7));
                for (int y = 0; y < 16; y++) set(w, sx, cy + y, sz, y > 11 ? Material.BLUE_ICE : Material.PACKED_ICE);
            }
        }
    }

    // -------------------------------------------------------------------------
    // T5: 영혼의 지하 대성당 (사진 2 스켈레톤 콜로서스 모티브 — 높이 38칸 고딕 성당!)
    // -------------------------------------------------------------------------
    private void buildTier5SoulCathedral(World w, int cx, int cy, int cz, int r, Palette pal) {
        int h = 38;
        buildRitualCircularArena(w, cx, cy, cz, r, h, pal, false);
        for (int i = 0; i < 12; i++) {
            double ang = i * Math.PI / 6.0;
            for (int y = 0; y < h; y++) {
                int px = cx + (int) Math.round(Math.cos(ang) * (r - 2));
                int pz = cz + (int) Math.round(Math.sin(ang) * (r - 2));
                set(w, px, cy + y, pz, y % 7 == 0 ? Material.SOUL_LANTERN : Material.POLISHED_DEEPSLATE);
                if (y > 22) {
                    double t = (y - 22) / (double) (h - 22);
                    int ax = cx + (int) Math.round(Math.cos(ang) * (r - 2) * (1.0 - t * 0.78));
                    int az = cz + (int) Math.round(Math.sin(ang) * (r - 2) * (1.0 - t * 0.78));
                    set(w, ax, cy + y, az, Material.DEEPSLATE_TILES);
                }
            }
        }
        for (int a = 0; a < 360; a += 12) {
            double rad = Math.toRadians(a);
            int lx = cx + (int) Math.round(Math.cos(rad) * 10);
            int lz = cz + (int) Math.round(Math.sin(rad) * 10);
            set(w, lx, cy + 28, lz, Material.IRON_BARS);
            if (a % 36 == 0) set(w, lx, cy + 27, lz, Material.SOUL_LANTERN);
        }
        // 시안 Top-Left 반영: 2층 고딕 아치 발코니 + 중앙 뼈 갈비 아치 제단 + 다단 샹들리에!
        for (int a = 0; a < 360; a += 6) {
            double rad = Math.toRadians(a);
            int bx = cx + (int) Math.round(Math.cos(rad) * (r - 4));
            int bz = cz + (int) Math.round(Math.sin(rad) * (r - 4));
            set(w, bx, cy + 12, bz, Material.DEEPSLATE_TILES);
            set(w, bx, cy + 13, bz, Material.IRON_BARS);
            if (a % 24 == 0) set(w, bx, cy + 14, bz, Material.SOUL_LANTERN);
        }
        // 중앙 뼈 갈비 아치 제단 (6개의 거대 곡선 뼈 아치!)
        for (int i = 0; i < 6; i++) {
            double ang = i * Math.PI / 3.0;
            for (int step = 0; step <= 8; step++) {
                double t = step / 8.0;
                double radLen = 7.0 - t * 3.5;
                int rx = cx + (int) Math.round(Math.cos(ang) * radLen);
                int rz = cz + (int) Math.round(Math.sin(ang) * radLen);
                int ry = cy + (int) Math.round(Math.sin(t * Math.PI * 0.65) * 9.0);
                set(w, rx, ry, rz, Material.BONE_BLOCK);
            }
        }
        for (int dx = -6; dx <= 6; dx += 4) {
            set(w, cx + dx, cy, cz + r - 6, Material.SOUL_SOIL);
            set(w, cx + dx, cy + 1, cz + r - 6, Material.SOUL_FIRE);
            for (int y = 0; y <= 16; y++) {
                set(w, cx + dx, cy + y, cz + r - 3, y % 3 == 0 ? Material.BONE_BLOCK : Material.DEEPSLATE_BRICKS);
            }
        }
    }

    // -------------------------------------------------------------------------
    // T6: 신성의 황금 지옥문 (사진 3 약속된 라단 모티브 — 높이 46칸 분열 석문 + 황금 빛기둥!)
    // -------------------------------------------------------------------------
    private void buildTier6DivinityGate(World w, int cx, int cy, int cz, int r, Palette pal) {
        buildRitualCircularArena(w, cx, cy, cz, r, 46, pal, true);
        for (int a = 0; a < 360; a += 3) {
            double rad = Math.toRadians(a);
            int lx = cx + (int) Math.round(Math.cos(rad) * (r - 1));
            int lz = cz + (int) Math.round(Math.sin(rad) * (r - 1));
            set(w, lx, cy - 1, lz, Material.MAGMA_BLOCK);
            if (a % 30 == 0) {
                for (int y = 0; y <= 18; y++) {
                    set(w, lx, cy + y, lz, y == 18 ? Material.GLOWSTONE : Material.GILDED_BLACKSTONE);
                }
            }
        }
        int gateZ = cz + r - 3;
        for (int y = 0; y <= 44; y++) {
            int gap = Math.max(4, 10 - y / 8);
            int towerW = Math.max(4, 11 - y / 7);
            for (int side : new int[]{-1, 1}) {
                for (int dx = 0; dx < towerW; dx++) {
                    int bx = cx + side * (gap + dx);
                    for (int dz = -2; dz <= 2; dz++) {
                        Material m = (dx == 0 && y % 4 == 0) ? Material.GOLD_BLOCK
                                : ((y + dx) % 3 == 0 ? Material.GILDED_BLACKSTONE : Material.BLACKSTONE);
                        set(w, bx, cy + y, gateZ + dz, m);
                    }
                }
            }
            if (y % 2 == 0) {
                set(w, cx, cy + y, gateZ, Material.YELLOW_STAINED_GLASS);
                set(w, cx - 2, cy + y, gateZ, Material.END_ROD);
                set(w, cx + 2, cy + y, gateZ, Material.END_ROD);
            }
        }
        // 시안 Top-Right 반영: 외곽 화산 절벽 & 용암 폭포 6줄기 + 부서진 흑금 기둥!
        for (int i = 0; i < 6; i++) {
            double ang = i * Math.PI / 3.0 + 0.5;
            int fx = cx + (int) Math.round(Math.cos(ang) * (r + 6));
            int fz = cz + (int) Math.round(Math.sin(ang) * (r + 6));
            for (int y = -2; y <= 26; y++) {
                set(w, fx, cy + y, fz, Material.ORANGE_STAINED_GLASS);
                set(w, fx + 1, cy + y, fz, Material.MAGMA_BLOCK);
                set(w, fx - 1, cy + y, fz, Material.BLACKSTONE);
            }
        }
        int[][] beams = {{-18, 12}, {18, 12}, {-24, -4}, {24, -4}, {-14, -18}, {14, -18}};
        for (int[] b : beams) {
            for (int y = 4; y <= 44; y++) {
                set(w, cx + b[0], cy + y, cz + b[1], (y % 5 == 0) ? Material.GLOWSTONE : Material.YELLOW_STAINED_GLASS);
            }
        }
    }

    // -------------------------------------------------------------------------
    // T7: 몽환의 심연 성채 (사진 1 아브렐슈드 모티브 — 부유 흑요석 성채 + 거대 보랏빛 아치 & 공중 수정!)
    // -------------------------------------------------------------------------
    private void buildTier7PhantomCitadel(World w, int cx, int cy, int cz, int r, Palette pal) {
        buildRitualCircularArena(w, cx, cy, cz, r, 48, pal, true);
        // 12개 부유 파단 흑요석 거석 기둥 + 공중 자수정 군집
        for (int i = 0; i < 12; i++) {
            double ang = i * Math.PI * 2.0 / 12.0;
            int px = cx + (int) Math.round(Math.cos(ang) * (r + 5));
            int pz = cz + (int) Math.round(Math.sin(ang) * (r + 5));
            int baseFloat = 4 + (i % 3) * 5;
            int height = 28 + (i % 4) * 5;
            for (int y = baseFloat; y <= baseFloat + height; y++) {
                if (y == baseFloat + height / 2 || y == baseFloat + height / 2 + 1) continue;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (Math.abs(dx) + Math.abs(dz) <= 1) {
                            Material m = (y % 6 == 0) ? Material.PURPLE_STAINED_GLASS
                                    : (y % 4 == 0 ? Material.AMETHYST_BLOCK : Material.OBSIDIAN);
                            set(w, px + dx, cy + y, pz + dz, m);
                        }
                    }
                }
            }
        }
        // 시안 Bottom-Left 반영: 바닥 보랏빛 5각/별 마법진 + 좌우 초거대 원형 자수정 고리 포탈 2개!
        for (int i = 0; i < 5; i++) {
            double a1 = i * Math.PI * 2.0 / 5.0;
            double a2 = ((i + 2) % 5) * Math.PI * 2.0 / 5.0;
            int x1 = (int) Math.round(Math.cos(a1) * 20), z1 = (int) Math.round(Math.sin(a1) * 20);
            int x2 = (int) Math.round(Math.cos(a2) * 20), z2 = (int) Math.round(Math.sin(a2) * 20);
            for (int s = 0; s <= 40; s++) {
                double t = s / 40.0;
                int mx = cx + (int) Math.round(x1 + (x2 - x1) * t);
                int mz = cz + (int) Math.round(z1 + (z2 - z1) * t);
                set(w, mx, cy - 1, mz, s % 4 == 0 ? Material.SEA_LANTERN : Material.AMETHYST_BLOCK);
            }
        }
        for (int side : new int[]{-1, 1}) {
            int ringCx = cx + side * 26;
            int ringCz = cz + 16;
            for (int deg = 0; deg < 360; deg += 5) {
                double rad = Math.toRadians(deg);
                int rx = ringCx + (int) Math.round(Math.cos(rad) * 14);
                int ry = cy + 16 + (int) Math.round(Math.sin(rad) * 14);
                set(w, rx, ry, ringCz, deg % 15 == 0 ? Material.AMETHYST_BLOCK : Material.OBSIDIAN);
                set(w, rx, ry, ringCz + 1, deg % 20 == 0 ? Material.PURPLE_STAINED_GLASS : Material.CRYING_OBSIDIAN);
            }
        }
        // 북쪽 하늘 거대 보랏빛 2중 초승달 차원 아치
        for (int ring : new int[]{24, 30}) {
            for (int a = -72; a <= 72; a += 4) {
                double rad = Math.toRadians(a);
                int ax = cx + (int) Math.round(Math.sin(rad) * ring);
                int ay = cy + 18 + (int) Math.round(Math.cos(rad) * ring);
                set(w, ax, ay, cz + r + 2, Material.AMETHYST_BLOCK);
                set(w, ax, ay - 1, cz + r + 2, Material.CRYING_OBSIDIAN);
                if (Math.abs(a) % 16 == 0) set(w, ax, ay + 1, cz + r + 2, Material.SEA_LANTERN);
            }
        }
    }

    // -------------------------------------------------------------------------
    // T8: 성좌의 천공 대성전 (사진 4 아스트랄 천룡 모티브 — 3중 기울어진 거대 성좌 고리!)
    // -------------------------------------------------------------------------
    private void buildTier8AstralSanctuary(World w, int cx, int cy, int cz, int r, Palette pal) {
        buildRitualCircularArena(w, cx, cy, cz, r, 54, pal, true);
        double[][] rings = {
                {34.0, 26.0, 0.38, 0.0},
                {38.0, 32.0, -0.35, 1.05},
                {28.0, 40.0, 0.28, 2.10}
        };
        for (double[] ring : rings) {
            double radius = ring[0];
            double centerY = cy + ring[1];
            double tilt = ring[2];
            double yaw = ring[3];
            for (int deg = 0; deg < 360; deg += 4) {
                double t = Math.toRadians(deg);
                double x0 = Math.cos(t) * radius;
                double z0 = Math.sin(t) * radius;
                double y1 = z0 * Math.sin(tilt);
                double z1 = z0 * Math.cos(tilt);
                double rx = x0 * Math.cos(yaw) - z1 * Math.sin(yaw);
                double rz = x0 * Math.sin(yaw) + z1 * Math.cos(yaw);
                int bx = cx + (int) Math.round(rx);
                int by = (int) Math.round(centerY + y1);
                int bz = cz + (int) Math.round(rz);
                Material m = (deg % 24 == 0) ? Material.SEA_LANTERN
                        : (deg % 12 == 0 ? Material.LIGHT_BLUE_STAINED_GLASS : Material.QUARTZ_BLOCK);
                set(w, bx, by, bz, m);
            }
        }
        // 시안 Bottom-Right 반영: 백수정 원형 열주 신전 기둥 24개 + 상단 링 + 부유 수정 오벨리스크 4기!
        for (int i = 0; i < 24; i++) {
            double ang = i * Math.PI * 2.0 / 24.0;
            int rx = cx + (int) Math.round(Math.cos(ang) * (r - 1));
            int rz = cz + (int) Math.round(Math.sin(ang) * (r - 1));
            if (Math.abs(rx - cx) <= 6 && rz < cz) continue; // 남쪽 입구 개방
            for (int y = 0; y <= 11; y++) {
                set(w, rx, cy + y, rz, (y == 0 || y == 11) ? Material.QUARTZ_BLOCK : Material.QUARTZ_PILLAR);
            }
            if (i % 6 == 0) {
                // 뾰족 첨탑
                for (int y = 12; y <= 19; y++) {
                    set(w, rx, cy + y, rz, y >= 17 ? Material.SEA_LANTERN : Material.QUARTZ_BLOCK);
                }
            }
        }
        for (int a = 0; a < 360; a += 3) {
            double rad = Math.toRadians(a);
            int rx = cx + (int) Math.round(Math.cos(rad) * (r - 1));
            int rz = cz + (int) Math.round(Math.sin(rad) * (r - 1));
            if (Math.abs(rx - cx) <= 6 && rz < cz) continue;
            set(w, rx, cy + 11, rz, Material.QUARTZ_BLOCK);
        }
        // 외곽 공중 부유 수정 오벨리스크 4기!
        for (int i = 0; i < 4; i++) {
            double ang = i * Math.PI / 2.0 + Math.PI / 4.0;
            int ox = cx + (int) Math.round(Math.cos(ang) * (r + 8));
            int oz = cz + (int) Math.round(Math.sin(ang) * (r + 8));
            for (int y = 8; y <= 24; y++) {
                int w2 = (y >= 12 && y <= 20) ? 1 : 0;
                for (int dx = -w2; dx <= w2; dx++) {
                    for (int dz = -w2; dz <= w2; dz++) {
                        set(w, ox + dx, cy + y, oz + dz, (dx == 0 && dz == 0) ? Material.SEA_LANTERN : Material.LIGHT_BLUE_STAINED_GLASS);
                    }
                }
            }
        }
        for (int i = 0; i < 8; i++) {
            double ang = i * Math.PI / 4.0;
            int px = cx + (int) Math.round(Math.cos(ang) * (r + 4));
            int pz = cz + (int) Math.round(Math.sin(ang) * (r + 4));
            for (int y = 4; y <= 26; y++) {
                set(w, px, cy + y, pz, (y == 26 || y == 14) ? Material.SEA_LANTERN : Material.QUARTZ_PILLAR);
            }
        }
    }

    public void buildOverworldGateway(Location center, DungeonTier tier) {
        World w = center.getWorld();
        if (w == null) return;
        Palette pal = paletteFor(tier);
        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                if (dx * dx + dz * dz <= 18) {
                    set(w, cx + dx, cy - 1, cz + dz, (dx + dz) % 2 == 0 ? pal.floorA : pal.accent);
                }
            }
        }
        buildGrandArch(w, cx, cy, cz, 4, 9, pal);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = 1; dy <= 6; dy++) {
                set(w, cx + dx, cy + dy, cz, Material.PURPLE_STAINED_GLASS_PANE);
            }
        }
        set(w, cx, cy, cz, Material.BEACON);
    }

    // -------------------------------------------------------------------------
    // 입체 원형 성전 아레나 (동심원 마법진 바닥 + 2단 원형 극장 벽면 — 단순 체커보드 완전 폐기!)
    // -------------------------------------------------------------------------
    private void buildRitualCircularArena(World w, int cx, int cy, int cz, int r, int h, Palette pal, boolean openSky) {
        int r2 = r * r;
        int wallInner2 = (r - 1) * (r - 1);
        int stepRing2 = (r - 3) * (r - 3);
        int midRingA = (r / 2) * (r / 2);
        int midRingB = (r / 2 - 1) * (r / 2 - 1);

        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 > r2) continue;
                boolean edge = d2 >= wallInner2;
                boolean stepRim = !edge && d2 >= stepRing2;
                boolean spoke = (Math.abs(dx) <= 1 || Math.abs(dz) <= 1 || Math.abs(Math.abs(dx) - Math.abs(dz)) <= 1);
                boolean ring = (d2 <= midRingA && d2 >= midRingB) || (d2 <= 25 && d2 >= 16);

                Material floorMat;
                if (edge) floorMat = pal.pillar;
                else if (d2 <= 9) floorMat = pal.accent;
                else if (ring) floorMat = (spoke ? pal.light : pal.accent);
                else if (spoke && d2 > 25) floorMat = pal.carpet;
                else floorMat = pal.floorA;

                set(w, cx + dx, cy - 1, cz + dz, floorMat);
                set(w, cx + dx, cy - 2, cz + dz, pal.subFloor);

                int maxClear = openSky ? 20 : h;
                for (int y = 0; y <= maxClear; y++) {
                    if (edge) {
                        if (!openSky) {
                            set(w, cx + dx, cy + y, cz + dz, (y <= 1 || y == h) ? pal.pillar : pal.wall);
                        } else if (y <= 3) {
                            set(w, cx + dx, cy + y, cz + dz, y == 3 ? pal.accent : pal.pillar);
                        } else {
                            set(w, cx + dx, cy + y, cz + dz, Material.AIR);
                        }
                    } else if (stepRim && y == 0 && Math.abs(dx) > 5) {
                        // 원형 극장 1단 계단 테두리 (입구 통로 제외)
                        set(w, cx + dx, cy, cz + dz, pal.floorB);
                    } else if (!openSky && y == h) {
                        set(w, cx + dx, cy + y, cz + dz, (spoke && (dx + dz) % 6 == 0) ? pal.light : pal.roof);
                    } else {
                        set(w, cx + dx, cy + y, cz + dz, Material.AIR);
                    }
                }
            }
        }
    }

    private void buildBridge(World w, int cx, int cy, int zStart, int zEnd, int halfW, Palette pal) {
        int minZ = Math.min(zStart, zEnd);
        int maxZ = Math.max(zStart, zEnd);
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = -halfW; x <= halfW; x++) {
                boolean rail = Math.abs(x) == halfW;
                set(w, cx + x, cy - 1, z, rail ? pal.pillar : (Math.abs(x) <= 1 ? pal.carpet : pal.floorA));
                set(w, cx + x, cy - 2, z, pal.subFloor);
                for (int y = 0; y <= 10; y++) {
                    if (rail && y <= 2) {
                        if (y == 2 && z % 4 == 0) set(w, cx + x, cy + y, z, pal.light);
                        else if (y <= 1) set(w, cx + x, cy + y, z, y == 1 ? pal.accent : pal.pillar);
                        else set(w, cx + x, cy + y, z, Material.AIR);
                    } else {
                        set(w, cx + x, cy + y, z, Material.AIR);
                    }
                }
            }
        }
    }

    private void buildGrandArch(World w, int cx, int cy, int cz, int halfW, int height, Palette pal) {
        for (int y = 0; y <= height; y++) {
            set(w, cx - halfW, cy + y, cz, y % 4 == 0 ? pal.accent : pal.pillar);
            set(w, cx + halfW, cy + y, cz, y % 4 == 0 ? pal.accent : pal.pillar);
        }
        // 계단식 고딕 아치 코너
        set(w, cx - halfW + 1, cy + height - 1, cz, pal.accent);
        set(w, cx + halfW - 1, cy + height - 1, cz, pal.accent);
        set(w, cx - halfW + 2, cy + height, cz, pal.pillar);
        set(w, cx + halfW - 2, cy + height, cz, pal.pillar);
        for (int x = -halfW; x <= halfW; x++) {
            set(w, cx + x, cy + height, cz, pal.accent);
            if (Math.abs(x) == halfW - 1 || x == 0) {
                set(w, cx + x, cy + height - 1, cz, pal.light);
            }
        }
    }

    private void buildGateWall(World w, int cx, int cy, int cz, int halfW, int height, Material gateMat) {
        for (int x = -halfW; x <= halfW; x++) {
            for (int y = 0; y <= height; y++) {
                set(w, cx + x, cy + y, cz, gateMat);
            }
        }
    }

    private void set(World w, int x, int y, int z, Material mat) {
        Block b = w.getBlockAt(x, y, z);
        if (b.getType() != mat) {
            b.setType(mat, false);
        }
    }

    private record Palette(
            Material floorA, Material floorB, Material subFloor, Material carpet,
            Material wall, Material pillar, Material accent, Material roof,
            Material light, Material gateClosed
    ) {}

    private Palette paletteFor(DungeonTier tier) {
        return switch (tier) {
            case ANCIENT_GROVE -> new Palette(
                    Material.MOSSY_STONE_BRICKS, Material.STONE_BRICKS, Material.COBBLESTONE, Material.MOSS_BLOCK,
                    Material.MOSSY_COBBLESTONE, Material.DARK_OAK_LOG, Material.CHISELED_STONE_BRICKS, Material.SPRUCE_PLANKS,
                    Material.SHROOMLIGHT, Material.OAK_FENCE
            );
            case SUNLIT_TOMB -> new Palette(
                    Material.SMOOTH_SANDSTONE, Material.CUT_SANDSTONE, Material.SANDSTONE, Material.ORANGE_TERRACOTTA,
                    Material.SANDSTONE, Material.CHISELED_SANDSTONE, Material.GOLD_BLOCK, Material.SMOOTH_SANDSTONE,
                    Material.GLOWSTONE, Material.IRON_BARS
            );
            case ABYSSAL_SANCTUM -> new Palette(
                    Material.PRISMARINE_BRICKS, Material.DARK_PRISMARINE, Material.PRISMARINE, Material.CYAN_CONCRETE,
                    Material.PRISMARINE, Material.DARK_PRISMARINE, Material.QUARTZ_BLOCK, Material.DARK_PRISMARINE,
                    Material.SEA_LANTERN, Material.IRON_BARS
            );
            case FROSTPEAK_CITADEL -> new Palette(
                    Material.PACKED_ICE, Material.SNOW_BLOCK, Material.STONE_BRICKS, Material.BLUE_ICE,
                    Material.POLISHED_DIORITE, Material.BLUE_ICE, Material.QUARTZ_BLOCK, Material.PACKED_ICE,
                    Material.SEA_LANTERN, Material.IRON_BARS
            );
            case SOUL_CATACOMB -> new Palette(
                    Material.DEEPSLATE_TILES, Material.DEEPSLATE_BRICKS, Material.COBBLED_DEEPSLATE, Material.CYAN_TERRACOTTA,
                    Material.DEEPSLATE_BRICKS, Material.POLISHED_DEEPSLATE, Material.BONE_BLOCK, Material.DEEPSLATE_TILES,
                    Material.SOUL_LANTERN, Material.IRON_BARS
            );
            case DIVINITY_GATE -> new Palette(
                    Material.POLISHED_BLACKSTONE_BRICKS, Material.BLACKSTONE, Material.NETHER_BRICKS, Material.RED_NETHER_BRICKS,
                    Material.BLACKSTONE, Material.GILDED_BLACKSTONE, Material.GOLD_BLOCK, Material.BLACKSTONE,
                    Material.GLOWSTONE, Material.IRON_BARS
            );
            case PHANTOM_CITADEL -> new Palette(
                    Material.POLISHED_BLACKSTONE_BRICKS, Material.OBSIDIAN, Material.BLACKSTONE, Material.PURPLE_CONCRETE,
                    Material.CRYING_OBSIDIAN, Material.OBSIDIAN, Material.AMETHYST_BLOCK, Material.OBSIDIAN,
                    Material.SEA_LANTERN, Material.PURPLE_STAINED_GLASS
            );
            case ASTRAL_SANCTUARY -> new Palette(
                    Material.QUARTZ_BLOCK, Material.CALCITE, Material.END_STONE_BRICKS, Material.LIGHT_BLUE_CONCRETE,
                    Material.QUARTZ_PILLAR, Material.QUARTZ_PILLAR, Material.LAPIS_BLOCK, Material.QUARTZ_BLOCK,
                    Material.SEA_LANTERN, Material.LIGHT_BLUE_STAINED_GLASS
            );
        };
    }

    private static final class VoidChunkGenerator extends ChunkGenerator {
        @Override public boolean shouldGenerateNoise() { return false; }
        @Override public boolean shouldGenerateSurface() { return false; }
        @Override public boolean shouldGenerateCaves() { return false; }
        @Override public boolean shouldGenerateDecorations() { return false; }
        @Override public boolean shouldGenerateMobs() { return false; }
        @Override public boolean shouldGenerateStructures() { return false; }
    }
}
