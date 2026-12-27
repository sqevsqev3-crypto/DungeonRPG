package com.example.dungeonrpg;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

/**
 * WorldEdit / FastAsyncWorldEdit (FAWE) .schem 고퀄리티 던전 맵 자동 붙여넣기 브리지!
 * - plugins/DungeonRPG/schematics/ 폴더에 tier1.schem ~ tier8.schem (또는 config.yml 지정 파일)을 넣으면
 *   레이드 시작 시 웅장한 건축 스키매틱 맵을 자동으로 붙여넣고 보스·봉인석·퇴장 포탈을 배치합니다!
 * - 파일이 없거나 WorldEdit/FAWE 미설치 시 내장 프로시저럴 대성전으로 자동 폴백!
 */
public final class SchematicArenaBridge {

    private final DungeonRPGPlugin plugin;
    private final File schematicsDir;
    private boolean available = false;

    public SchematicArenaBridge(DungeonRPGPlugin plugin) {
        this.plugin = plugin;
        this.schematicsDir = new File(plugin.getDataFolder(), "schematics");
    }

    public void init() {
        if (!schematicsDir.exists()) {
            schematicsDir.mkdirs();
        }
        File readme = new File(schematicsDir, "README_맵적용법.txt");
        if (!readme.exists()) {
            String guide = """
                    ================================================================
                    DungeonRPG 웅장한 던전 스키매틱(.schem) 맵 적용 방법
                    ================================================================
                    1. 서버 plugins/ 폴더에 FastAsyncWorldEdit (FAWE) 또는 WorldEdit 설치
                    2. PlanetMinecraft / BuiltByBit 등에서 받은 고퀄리티 보스 아레나/던전
                       .schem 파일을 이 폴더(plugins/DungeonRPG/schematics/)에 넣습니다.
                       - 예시 파일명:
                         tier1.schem (고대 숲)
                         tier2.schem (태양 사막)
                         tier3.schem (심해 신전)
                         tier4.schem (설산 요새)
                         tier5.schem (영혼의 대성당)
                         tier6.schem (신성의 황금 지옥문)
                         tier7.schem (몽환의 심연 성채)
                         tier8.schem (성좌의 천공 대성전)
                    3. 게임 안에서 /던전관리 스키매틱목록 으로 인식 여부 확인!
                    4. config.yml 의 schematics 섹션에서 스폰/보스 좌표 오프셋을 미세조정할 수 있습니다.
                    ================================================================
                    """;
            try {
                Files.writeString(readme.toPath(), guide, StandardCharsets.UTF_8);
            } catch (IOException ignored) {}
        }

        Plugin fawe = Bukkit.getPluginManager().getPlugin("FastAsyncWorldEdit");
        Plugin we = Bukkit.getPluginManager().getPlugin("WorldEdit");
        available = (fawe != null && fawe.isEnabled()) || (we != null && we.isEnabled());
        if (available) {
            plugin.getLogger().info("[SchematicArenaBridge] WorldEdit/FAWE 연동 성공! (.schem 고퀄 던전 맵 자동 로딩 활성화)");
        } else {
            plugin.getLogger().info("[SchematicArenaBridge] WorldEdit/FAWE 미설치 — 내장 프로시저럴 대성전으로 동작합니다.");
        }
    }

    public boolean isAvailable() {
        return available;
    }

    public File getSchematicFile(String fileName) {
        if (fileName == null || fileName.isBlank()) return null;
        File f = new File(schematicsDir, fileName);
        if (f.exists() && f.isFile()) return f;
        if (!fileName.endsWith(".schem")) {
            File f2 = new File(schematicsDir, fileName + ".schem");
            if (f2.exists() && f2.isFile()) return f2;
        }
        return null;
    }

    public List<String> listSchematics() {
        List<String> list = new ArrayList<>();
        File[] files = schematicsDir.listFiles();
        if (files == null) return list;
        for (File f : files) {
            if (f.isFile() && (f.getName().endsWith(".schem") || f.getName().endsWith(".schematic"))) {
                list.add(f.getName());
            }
        }
        return list;
    }

    /**
     * WorldEdit / FAWE 리플렉션 API로 .schem 파일을 지정 위치에 붙여넣습니다.
     */
    public boolean pasteSchematic(File schemFile, Location origin) {
        if (!available || schemFile == null || !schemFile.exists() || origin == null || origin.getWorld() == null) {
            return false;
        }
        try {
            Class<?> formatsCls = Class.forName("com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats");
            Object format = formatsCls.getMethod("findByFile", File.class).invoke(null, schemFile);
            if (format == null) return false;

            Object clipboard;
            try (InputStream is = new FileInputStream(schemFile);
                 AutoCloseable reader = (AutoCloseable) format.getClass().getMethod("getReader", InputStream.class).invoke(format, is)) {
                clipboard = reader.getClass().getMethod("read").invoke(reader);
            }
            if (clipboard == null) return false;

            Class<?> adapterCls = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter");
            Object weWorld = adapterCls.getMethod("adapt", World.class).invoke(null, origin.getWorld());

            Class<?> weCls = Class.forName("com.sk89q.worldedit.WorldEdit");
            Object weInst = weCls.getMethod("getInstance").invoke(null);
            Class<?> weWorldCls = Class.forName("com.sk89q.worldedit.world.World");

            try (AutoCloseable editSession = (AutoCloseable) weCls.getMethod("newEditSession", weWorldCls).invoke(weInst, weWorld)) {
                Class<?> clipCls = Class.forName("com.sk89q.worldedit.extent.clipboard.Clipboard");
                Class<?> holderCls = Class.forName("com.sk89q.worldedit.session.ClipboardHolder");
                Constructor<?> holderCtor = holderCls.getConstructor(clipCls);
                Object holder = holderCtor.newInstance(clipboard);

                Class<?> extentCls = Class.forName("com.sk89q.worldedit.extent.Extent");
                Object pasteBuilder = holderCls.getMethod("createPaste", extentCls).invoke(holder, editSession);

                Class<?> bv3Cls = Class.forName("com.sk89q.worldedit.math.BlockVector3");
                Object bv3 = bv3Cls.getMethod("at", int.class, int.class, int.class)
                        .invoke(null, origin.getBlockX(), origin.getBlockY(), origin.getBlockZ());

                pasteBuilder = pasteBuilder.getClass().getMethod("to", bv3Cls).invoke(pasteBuilder, bv3);
                pasteBuilder = pasteBuilder.getClass().getMethod("ignoreAirBlocks", boolean.class).invoke(pasteBuilder, true);
                Object operation = pasteBuilder.getClass().getMethod("build").invoke(pasteBuilder);

                Class<?> opsCls = Class.forName("com.sk89q.worldedit.function.operation.Operations");
                Class<?> opCls = Class.forName("com.sk89q.worldedit.function.operation.Operation");
                opsCls.getMethod("complete", opCls).invoke(null, operation);
            }
            plugin.getLogger().info("[SchematicArenaBridge] 스키매틱 맵 소환 완료: " + schemFile.getName()
                    + " @ " + origin.getBlockX() + "," + origin.getBlockY() + "," + origin.getBlockZ());
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "[SchematicArenaBridge] 스키매틱 붙여넣기 실패: " + schemFile.getName(), t);
            return false;
        }
    }
}
