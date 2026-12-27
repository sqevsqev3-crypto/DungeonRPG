package com.example.dungeonrpg;

import com.example.dungeonrpg.DungeonEnums.DungeonTier;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.block.Block;
import org.bukkit.generator.ChunkGenerator;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 전용 보이드 월드(dungeon_world) 생성 및 8대 던전 프로시저럴 웅장 건축 엔진.
 * - T1~T4: 정통 3구역 던전 (180~195블록, 높이 22~28칸)
 * - T5: 영혼의 지하 대성당 (높이 38칸 고딕 아치 + 영혼 랜턴 샹들리에)
 * - T6: 신성의 황금 지옥문 (높이 46칸 분열 거대 석문 + 6개 수직 황금 빛기둥 + 용암 폭포)
 * - T7: 몽환의 심연 성채 (높이 48칸 허공 부유 흑요석 기둥 + 역전 자수정 아치 + 차원 수정)
 * - T8: 성좌의 천공 대성전 (높이 54칸 백수정 대제단 + 공중 회전형 3중 기울어진 성좌 고리)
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

        Palette pal = paletteFor(tier);
        boolean openSky = tier.tier >= 6; // T6~T8은 하늘/별빛이 열린 초대형 야외 신전·성채!

        // -----------------------------------------------------------------
        // 1구역: 모험 회랑 (Z = 0 .. 72, 폭 15칸) + 봉인석 3개
        // -----------------------------------------------------------------
        int corrLen = 72;
        int corrHalfW = 7;
        int corrH = openSky ? 16 : 12;

        // 입구 거대 포탈 아치
        buildArch(w, baseX, baseY, baseZ - 1, corrHalfW + 2, corrH + 4, pal.pillar, pal.accent, pal.light);

        for (int z = -4; z <= corrLen; z++) {
            for (int x = -corrHalfW; x <= corrHalfW; x++) {
                boolean border = Math.abs(x) == corrHalfW;
                boolean centerStrip = Math.abs(x) <= 1;
                Material floorMat = border ? pal.pillar : (centerStrip ? pal.carpet : ((x + z) % 2 == 0 ? pal.floorA : pal.floorB));
                set(w, baseX + x, baseY - 1, baseZ + z, floorMat);
                set(w, baseX + x, baseY - 2, baseZ + z, pal.subFloor);

                // 공간 비우기
                for (int y = 0; y <= corrH; y++) {
                    if (border) {
                        if (!openSky) {
                            set(w, baseX + x, baseY + y, baseZ + z, (y == 0 || y == corrH) ? pal.pillar : pal.wall);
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
            // 12블록마다 웅장한 기둥 아치 + 조명
            if (z > 4 && z < corrLen - 4 && z % 12 == 0) {
                buildArch(w, baseX, baseY, baseZ + z, corrHalfW, openSky ? 14 : corrH, pal.pillar, pal.accent, pal.light);
            }
        }

        // 봉인석 3개 위치 (Z = 20, 42, 62)
        List<Location> seals = new ArrayList<>();
        int[] sealZs = {20, 42, 62};
        for (int sz : sealZs) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    set(w, baseX + dx, baseY, baseZ + sz + dz, pal.accent);
                }
            }
            set(w, baseX, baseY + 1, baseZ + sz, pal.light);
            seals.add(new Location(w, baseX + 0.5, baseY + 1.5, baseZ + sz + 0.5));
        }

        // -----------------------------------------------------------------
        // 2구역: 중간보스 돔 (중심 Z = 98, 반지름 20칸)
        // -----------------------------------------------------------------
        int midCenterZ = 98;
        int midR = 20;
        int midH = openSky ? 24 : 18;
        buildCircularRoom(w, baseX, baseY, baseZ + midCenterZ, midR, midH, pal, openSky);
        // 2구역 연결 브릿지
        buildBridge(w, baseX, baseY, baseZ + corrLen, baseZ + midCenterZ - midR + 2, 5, pal);

        // 2구역→3구역 차단 관문 (Z = midCenterZ + midR + 2)
        int gateZ = midCenterZ + midR + 2;
        Location midGateLoc = new Location(w, baseX + 0.5, baseY + 1.0, baseZ + gateZ + 0.5);
        buildGateWall(w, baseX, baseY, baseZ + gateZ, 5, 9, pal.gateClosed);
        buildArch(w, baseX, baseY, baseZ + gateZ, 7, 13, pal.pillar, pal.accent, pal.light);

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
        Location finalEntry = new Location(w, baseX + 0.5, baseY + 1.0, baseZ + finalCenterZ - finalR + 6.5, 0f, 0f);
        Location finalBoss = new Location(w, baseX + 0.5, baseY + 1.0, baseZ + finalCenterZ + 10.5, 180f, 0f);

        return new ArenaLayout(spawn, seals, midBoss, midGateLoc, buffAltarLoc, finalBoss, finalEntry, finalR);
    }

    public void openBossGate(Location gateLoc) {
        World w = gateLoc.getWorld();
        if (w == null) return;
        int cx = gateLoc.getBlockX();
        int cy = gateLoc.getBlockY() - 1;
        int cz = gateLoc.getBlockZ();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dy = 0; dy <= 9; dy++) {
                set(w, cx + dx, cy + dy, cz, Material.AIR);
            }
        }
    }

    public void buildBuffAltar(Location altarLoc, DungeonTier tier) {
        World w = altarLoc.getWorld();
        if (w == null) return;
        int cx = altarLoc.getBlockX();
        int cy = altarLoc.getBlockY() - 1;
        int cz = altarLoc.getBlockZ();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                set(w, cx + dx, cy, cz + dz, Math.abs(dx) == 2 || Math.abs(dz) == 2 ? Material.GOLD_BLOCK : Material.QUARTZ_BLOCK);
            }
        }
        set(w, cx, cy + 1, cz, Material.BEACON);
    }

    // -------------------------------------------------------------------------
    // T1~T4 표준 최종 보스 성전
    // -------------------------------------------------------------------------
    private void buildStandardFinalSanctuary(World w, int cx, int cy, int cz, int r, DungeonTier tier, Palette pal) {
        int h = tier.ceilingHeight;
        buildCircularRoom(w, cx, cy, cz, r, h, pal, false);
        // 8방위 거대 기둥 + 테마 중심 장식
        for (int i = 0; i < 8; i++) {
            double ang = i * Math.PI / 4.0;
            int px = cx + (int) Math.round(Math.cos(ang) * (r - 5));
            int pz = cz + (int) Math.round(Math.sin(ang) * (r - 5));
            for (int y = 0; y < h; y++) {
                set(w, px, cy + y, pz, pal.pillar);
                if (y == 3 || y == h - 4) set(w, px, cy + y, pz, pal.light);
            }
        }
        if (tier == DungeonTier.ANCIENT_GROVE) {
            // 북쪽 거대 세계수 줄기 & 빛나는 잎 캐노피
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
            // 사막 4대 황금 오벨리스크
            int[][] obs = {{-14, 10}, {14, 10}, {-14, -10}, {14, -10}};
            for (int[] o : obs) {
                for (int y = 0; y < 14; y++) set(w, cx + o[0], cy + y, cz + o[1], y == 13 ? Material.GOLD_BLOCK : Material.CHISELED_SANDSTONE);
            }
        } else if (tier == DungeonTier.ABYSSAL_SANCTUM) {
            // 심해 바다 랜턴 천장 성좌 고리
            for (int a = 0; a < 360; a += 15) {
                double rad = Math.toRadians(a);
                set(w, cx + (int) Math.round(Math.cos(rad) * 16), cy + h - 2, cz + (int) Math.round(Math.sin(rad) * 16), Material.SEA_LANTERN);
            }
        } else if (tier == DungeonTier.FROSTPEAK_CITADEL) {
            // 빙하 수정 첨탑 6개
            for (int i = 0; i < 6; i++) {
                double ang = i * Math.PI / 3.0;
                int sx = cx + (int) Math.round(Math.cos(ang) * (r - 7));
                int sz = cz + (int) Math.round(Math.sin(ang) * (r - 7));
                for (int y = 0; y < 15; y++) set(w, sx, cy + y, sz, y > 10 ? Material.BLUE_ICE : Material.PACKED_ICE);
            }
        }
    }

    // -------------------------------------------------------------------------
    // T5: 영혼의 지하 대성당 (사진 2 스켈레톤 콜로서스 모티브 — 높이 38칸 고딕 성당!)
    // -------------------------------------------------------------------------
    private void buildTier5SoulCathedral(World w, int cx, int cy, int cz, int r, Palette pal) {
        int h = 38;
        buildCircularRoom(w, cx, cy, cz, r, h, pal, false);
        // 12방위 고딕 리브 기둥 & 천장 교차 아치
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
        // 중앙 공중 초대형 영혼 샹들리에 + 북쪽 거대 해골 제단 화로
        for (int a = 0; a < 360; a += 12) {
            double rad = Math.toRadians(a);
            int lx = cx + (int) Math.round(Math.cos(rad) * 10);
            int lz = cz + (int) Math.round(Math.sin(rad) * 10);
            set(w, lx, cy + 28, lz, Material.IRON_BARS);
            if (a % 36 == 0) set(w, lx, cy + 27, lz, Material.SOUL_LANTERN);
        }
        for (int dx = -6; dx <= 6; dx += 4) {
            set(w, cx + dx, cy, cz + r - 6, Material.SOUL_SOIL);
            set(w, cx + dx, cy + 1, cz + r - 6, Material.SOUL_FIRE);
            for (int y = 0; y <= 14; y++) {
                set(w, cx + dx, cy + y, cz + r - 3, y % 3 == 0 ? Material.BONE_BLOCK : Material.DEEPSLATE_BRICKS);
            }
        }
    }

    // -------------------------------------------------------------------------
    // T6: 신성의 황금 지옥문 (사진 3 약속된 라단 모티브 — 높이 46칸 분열 석문 + 황금 빛기둥!)
    // -------------------------------------------------------------------------
    private void buildTier6DivinityGate(World w, int cx, int cy, int cz, int r, Palette pal) {
        // 야외 원형 황금-흑요석 대전장 + 외곽 용암 해자
        buildCircularRoom(w, cx, cy, cz, r, 46, pal, true);
        // 외곽 용암 장식 링 (반지름 r-1)
        for (int a = 0; a < 360; a += 3) {
            double rad = Math.toRadians(a);
            int lx = cx + (int) Math.round(Math.cos(rad) * (r - 1));
            int lz = cz + (int) Math.round(Math.sin(rad) * (r - 1));
            set(w, lx, cy - 1, lz, Material.MAGMA_BLOCK);
            if (a % 30 == 0) {
                for (int y = 0; y <= 16; y++) {
                    set(w, lx, cy + y, lz, y == 16 ? Material.GLOWSTONE : Material.GILDED_BLACKSTONE);
                }
            }
        }
        // 북쪽 초거대 분열 석문 (Gate of Divinity! 좌·우 44칸 높이 쌍탑, 가운데 신성의 빛 틈!)
        int gateZ = cz + r - 3;
        for (int y = 0; y <= 44; y++) {
            int gap = Math.max(4, 10 - y / 8); // 위로 갈수록 웅장하게 좁혀지며 갈라진 거대 석문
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
            // 중앙 틈에서 하늘로 치솟는 신성 황금 빛기둥!
            if (y % 2 == 0) {
                set(w, cx, cy + y, gateZ, Material.YELLOW_STAINED_GLASS);
                set(w, cx - 2, cy + y, gateZ, Material.END_ROD);
                set(w, cx + 2, cy + y, gateZ, Material.END_ROD);
            }
        }
        // 대전장 사방 6개 수직 황금 빛기둥 (하늘에서 내려쬐는 신광 연출!)
        int[][] beams = {{-18, 12}, {18, 12}, {-24, -4}, {24, -4}, {-14, -18}, {14, -18}};
        for (int[] b : beams) {
            for (int y = 4; y <= 44; y++) {
                set(w, cx + b[0], cy + y, cz + b[1], (y % 5 == 0) ? Material.GLOWSTONE : Material.YELLOW_STAINED_GLASS);
            }
        }
    }

    // -------------------------------------------------------------------------
    // T7: 몽환의 심연 성채 (사진 1 아브렐슈드 모티브 — 부유 흑요석 기둥 + 보랏빛 차원 아치!)
    // -------------------------------------------------------------------------
    private void buildTier7PhantomCitadel(World w, int cx, int cy, int cz, int r, Palette pal) {
        buildCircularRoom(w, cx, cy, cz, r, 48, pal, true);
        // 바닥에 빛나는 보랏빛 마법진 8각 문양
        for (int a = 0; a < 360; a += 2) {
            double rad = Math.toRadians(a);
            set(w, cx + (int) Math.round(Math.cos(rad) * 16), cy - 1, cz + (int) Math.round(Math.sin(rad) * 16), Material.AMETHYST_BLOCK);
            set(w, cx + (int) Math.round(Math.cos(rad) * 28), cy - 1, cz + (int) Math.round(Math.sin(rad) * 28), Material.CRYING_OBSIDIAN);
        }
        // 허공에 부서진 채 떠 있는 초대형 흑요석 거석 기둥 10개 (높이 46칸!)
        for (int i = 0; i < 10; i++) {
            double ang = i * Math.PI * 2.0 / 10.0;
            int px = cx + (int) Math.round(Math.cos(ang) * (r + 5));
            int pz = cz + (int) Math.round(Math.sin(ang) * (r + 5));
            int baseFloat = 5 + (i % 3) * 5;
            int height = 26 + (i % 4) * 5;
            for (int y = baseFloat; y <= baseFloat + height; y++) {
                if (y == baseFloat + height / 2 || y == baseFloat + height / 2 + 1) continue; // 공중 파단 틈!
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
        // 북쪽 하늘 거대 보랏빛 초승달 차원 아치
        for (int a = -70; a <= 70; a += 5) {
            double rad = Math.toRadians(a);
            int ax = cx + (int) Math.round(Math.sin(rad) * 24);
            int ay = cy + 20 + (int) Math.round(Math.cos(rad) * 24);
            set(w, ax, ay, cz + r + 2, Material.AMETHYST_BLOCK);
            set(w, ax, ay - 1, cz + r + 2, Material.CRYING_OBSIDIAN);
            if (Math.abs(a) % 20 == 0) set(w, ax, ay + 1, cz + r + 2, Material.SEA_LANTERN);
        }
    }

    // -------------------------------------------------------------------------
    // T8: 성좌의 천공 대성전 (사진 4 아스트랄 천룡 모티브 — 3중 기울어진 거대 성좌 고리!)
    // -------------------------------------------------------------------------
    private void buildTier8AstralSanctuary(World w, int cx, int cy, int cz, int r, Palette pal) {
        buildCircularRoom(w, cx, cy, cz, r, 54, pal, true);
        // 바닥 백수정 + 청금석 + 바다랜턴 은하수 성좌 원반
        for (int a = 0; a < 360; a += 2) {
            double rad = Math.toRadians(a);
            set(w, cx + (int) Math.round(Math.cos(rad) * 14), cy - 1, cz + (int) Math.round(Math.sin(rad) * 14), Material.SEA_LANTERN);
            set(w, cx + (int) Math.round(Math.cos(rad) * 26), cy - 1, cz + (int) Math.round(Math.sin(rad) * 26), Material.LAPIS_BLOCK);
            set(w, cx + (int) Math.round(Math.cos(rad) * 38), cy - 1, cz + (int) Math.round(Math.sin(rad) * 38), Material.QUARTZ_BLOCK);
        }
        // 하늘을 감싸는 3중 초거대 기울어진 성좌 고리 (Starlight Orbital Rings, 최고 높이 54칸!)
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
        // 사방 부유 성좌 별기둥 8개
        for (int i = 0; i < 8; i++) {
            double ang = i * Math.PI / 4.0;
            int px = cx + (int) Math.round(Math.cos(ang) * (r + 4));
            int pz = cz + (int) Math.round(Math.sin(ang) * (r + 4));
            for (int y = 4; y <= 24; y++) {
                set(w, px, cy + y, pz, (y == 24 || y == 14) ? Material.SEA_LANTERN : Material.QUARTZ_PILLAR);
            }
        }
    }

    /**
     * 야생 거대 관문 랜드마크 건축 (최초 발견 해금용!)
     */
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
        buildArch(w, cx, cy, cz, 4, 9, pal.pillar, pal.accent, pal.light);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = 1; dy <= 6; dy++) {
                set(w, cx + dx, cy + dy, cz, Material.PURPLE_STAINED_GLASS_PANE);
            }
        }
        set(w, cx, cy, cz, Material.BEACON);
    }

    // -------------------------------------------------------------------------
    // 공용 건축 프리미티브
    // -------------------------------------------------------------------------
    private void buildCircularRoom(World w, int cx, int cy, int cz, int r, int h, Palette pal, boolean openSky) {
        int r2 = r * r;
        int wallInner2 = (r - 1) * (r - 1);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 > r2) continue;
                boolean edge = d2 >= wallInner2;
                Material floorMat = edge ? pal.pillar
                        : (d2 <= 16 ? pal.accent : ((dx + dz) % 2 == 0 ? pal.floorA : pal.floorB));
                set(w, cx + dx, cy - 1, cz + dz, floorMat);
                set(w, cx + dx, cy - 2, cz + dz, pal.subFloor);

                int maxClear = openSky ? 18 : h;
                for (int y = 0; y <= maxClear; y++) {
                    if (edge) {
                        if (!openSky) {
                            set(w, cx + dx, cy + y, cz + dz, (y == 0 || y == h) ? pal.pillar : pal.wall);
                        } else if (y <= 2) {
                            set(w, cx + dx, cy + y, cz + dz, y == 2 ? pal.accent : pal.pillar);
                        } else {
                            set(w, cx + dx, cy + y, cz + dz, Material.AIR);
                        }
                    } else if (!openSky && y == h) {
                        set(w, cx + dx, cy + y, cz + dz, ((dx + dz) % 6 == 0) ? pal.light : pal.roof);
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
                    if (rail && y <= 1) {
                        set(w, cx + x, cy + y, z, y == 1 && z % 4 == 0 ? pal.light : pal.accent);
                    } else {
                        set(w, cx + x, cy + y, z, Material.AIR);
                    }
                }
            }
        }
    }

    private void buildArch(World w, int cx, int cy, int cz, int halfW, int height,
                           Material pillar, Material accent, Material light) {
        for (int y = 0; y <= height; y++) {
            set(w, cx - halfW, cy + y, cz, pillar);
            set(w, cx + halfW, cy + y, cz, pillar);
        }
        for (int x = -halfW; x <= halfW; x++) {
            set(w, cx + x, cy + height, cz, accent);
            if (Math.abs(x) == halfW - 1 || x == 0) {
                set(w, cx + x, cy + height - 1, cz, light);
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
                    Material.OBSIDIAN, Material.POLISHED_BLACKSTONE, Material.BLACKSTONE, Material.PURPLE_CONCRETE,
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
        @Override
        public boolean shouldGenerateNoise() { return false; }
        @Override
        public boolean shouldGenerateSurface() { return false; }
        @Override
        public boolean shouldGenerateCaves() { return false; }
        @Override
        public boolean shouldGenerateDecorations() { return false; }
        @Override
        public boolean shouldGenerateMobs() { return false; }
        @Override
        public boolean shouldGenerateStructures() { return false; }
    }
}
