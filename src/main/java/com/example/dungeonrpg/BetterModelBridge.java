package com.example.dungeonrpg;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * BetterModel (무료 오픈소스 · Paper 26.3 지원) & ModelEngine 4 자동 감지 리플렉션 브리지!
 * - 서버에 BetterModel(또는 ModelEngine)이 설치되어 있고 plugins/BetterModel/models/<name>.bbmodel 이 있으면
 *   시안과 100% 동일한 Blockbench 3D 관절 애니메이션 보스를 우리 던전 보스 히트박스에 자동 결합!
 * - 미설치/미등록 티어는 기존 자체 커스텀 마네킹 + 3D 복셀 모델로 안전하게 폴백!
 */
public final class BetterModelBridge {

    public enum EngineType { NONE, BETTER_MODEL, MODEL_ENGINE }

    private final DungeonRPGPlugin plugin;
    private EngineType engineType = EngineType.NONE;
    private final Map<UUID, Object> activeTrackers = new ConcurrentHashMap<>();

    public BetterModelBridge(DungeonRPGPlugin plugin) {
        this.plugin = plugin;
    }

    public void detectEngine() {
        Plugin bm = Bukkit.getPluginManager().getPlugin("BetterModel");
        if (bm != null && bm.isEnabled()) {
            engineType = EngineType.BETTER_MODEL;
            plugin.getLogger().info("[BetterModelBridge] BetterModel 연동 성공! (.bbmodel 3D 보스 모델 & 애니메이션 자동 활성화)");
            return;
        }
        Plugin meg = Bukkit.getPluginManager().getPlugin("ModelEngine");
        if (meg != null && meg.isEnabled()) {
            engineType = EngineType.MODEL_ENGINE;
            plugin.getLogger().info("[BetterModelBridge] ModelEngine 연동 성공! (.bbmodel 3D 보스 모델 자동 활성화)");
            return;
        }
        engineType = EngineType.NONE;
        plugin.getLogger().info("[BetterModelBridge] BetterModel 미설치 — 기본 내장 커스텀 마네킹+3D 보스 모드로 동작합니다.");
    }

    public EngineType getEngineType() {
        return engineType;
    }

    public boolean isAvailable() {
        return engineType != EngineType.NONE;
    }

    /**
     * 현재 BetterModel / ModelEngine에 로드된 .bbmodel 목록 조회 (/던전관리 모델목록)
     */
    public List<String> listLoadedModels() {
        List<String> out = new ArrayList<>();
        if (engineType == EngineType.BETTER_MODEL) {
            try {
                Class<?> bmCls = Class.forName("kr.toxicity.model.api.BetterModel");
                for (String mName : new String[]{"modelKeys", "models"}) {
                    try {
                        Method m = bmCls.getMethod(mName);
                        Object res = m.invoke(null);
                        if (res instanceof Collection<?> col) {
                            for (Object o : col) {
                                if (o instanceof String s) out.add(s);
                                else if (o != null) {
                                    try {
                                        Method nameM = o.getClass().getMethod("name");
                                        Object n = nameM.invoke(o);
                                        if (n != null) out.add(n.toString());
                                    } catch (Throwable ignored) {
                                        out.add(o.toString());
                                    }
                                }
                            }
                            return out;
                        }
                    } catch (NoSuchMethodException ignored) {}
                }
            } catch (Throwable t) {
                plugin.getLogger().log(Level.FINE, "BetterModel 목록 조회 실패", t);
            }
        } else if (engineType == EngineType.MODEL_ENGINE) {
            try {
                Class<?> api = Class.forName("com.ticxo.modelengine.api.ModelEngineAPI");
                Object reg = api.getMethod("getBlueprintRegistry").invoke(null);
                Object keys = reg.getClass().getMethod("getKeys").invoke(reg);
                if (keys instanceof Collection<?> col) {
                    for (Object o : col) out.add(String.valueOf(o));
                }
            } catch (Throwable ignored) {}
        }
        return out;
    }

    /**
     * 보스 엔티티에 지정한 .bbmodel 3D 모델 결합! 성공 시 true 반환.
     */
    public boolean attachModel(LivingEntity entity, String modelName) {
        if (entity == null || modelName == null || modelName.isBlank() || !isAvailable()) return false;
        if (engineType == EngineType.BETTER_MODEL) {
            return attachBetterModel(entity, modelName.trim());
        }
        if (engineType == EngineType.MODEL_ENGINE) {
            return attachModelEngine(entity, modelName.trim());
        }
        return false;
    }

    private boolean attachBetterModel(LivingEntity entity, String modelName) {
        try {
            Class<?> bmCls = Class.forName("kr.toxicity.model.api.BetterModel");
            Method modelMethod = bmCls.getMethod("model", String.class);
            Object optObj = modelMethod.invoke(null, modelName);
            if (!(optObj instanceof Optional<?> opt) || opt.isEmpty()) {
                return false;
            }
            Object renderer = opt.get();
            Object tracker = null;

            // BetterModel 2.x/3.x: BukkitAdapter.adapt(entity) -> renderer.create(baseEntity)
            try {
                Class<?> adapterCls = Class.forName("kr.toxicity.model.api.bukkit.platform.BukkitAdapter");
                Method adaptM = adapterCls.getMethod("adapt", Entity.class);
                Object adapted = adaptM.invoke(null, entity);
                for (Method m : renderer.getClass().getMethods()) {
                    if (m.getName().equals("create") && m.getParameterCount() == 1
                            && m.getParameterTypes()[0].isAssignableFrom(adapted.getClass())) {
                        tracker = m.invoke(renderer, adapted);
                        break;
                    }
                }
                if (tracker == null) {
                    // 2-arg create(BaseEntity, TrackerModifier)
                    Class<?> modCls = Class.forName("kr.toxicity.model.api.tracker.TrackerModifier");
                    Object defMod = modCls.getField("DEFAULT").get(null);
                    for (Method m : renderer.getClass().getMethods()) {
                        if (m.getName().equals("create") && m.getParameterCount() == 2
                                && m.getParameterTypes()[0].isAssignableFrom(adapted.getClass())) {
                            tracker = m.invoke(renderer, adapted, defMod);
                            break;
                        }
                    }
                }
            } catch (Throwable ignored) {}

            // BetterModel 1.x fallback: renderer.create(Entity)
            if (tracker == null) {
                for (Method m : renderer.getClass().getMethods()) {
                    if (m.getName().equals("create") && m.getParameterCount() == 1
                            && m.getParameterTypes()[0].isAssignableFrom(entity.getClass())) {
                        tracker = m.invoke(renderer, entity);
                        break;
                    }
                }
            }

            if (tracker != null) {
                activeTrackers.put(entity.getUniqueId(), tracker);
                playAnimation(entity.getUniqueId(), "spawn", "idle");
                return true;
            }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "[BetterModel] 모델 적용 실패: " + modelName, t);
        }
        return false;
    }

    private boolean attachModelEngine(LivingEntity entity, String modelName) {
        try {
            Class<?> api = Class.forName("com.ticxo.modelengine.api.ModelEngineAPI");
            Object modeled = api.getMethod("createModeledEntity", Entity.class).invoke(null, entity);
            Object active = api.getMethod("createActiveModel", String.class).invoke(null, modelName);
            if (modeled == null || active == null) return false;
            for (Method m : modeled.getClass().getMethods()) {
                if (m.getName().equals("addModel") && m.getParameterCount() == 2) {
                    m.invoke(modeled, active, true);
                    activeTrackers.put(entity.getUniqueId(), active);
                    return true;
                }
            }
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "[ModelEngine] 모델 적용 실패: " + modelName, t);
        }
        return false;
    }

    /**
     * 보스 공격 / 스킬 시전 / 무력화 스턴 / 사망 시 .bbmodel 관절 애니메이션 자동 재생!
     * 크리에이터마다 애니메이션 이름이 조금씩 다르므로 후보 이름(aliases)을 순차 시도합니다.
     */
    public void playAnimation(UUID entityId, String... candidateNames) {
        Object tracker = activeTrackers.get(entityId);
        if (tracker == null || candidateNames == null) return;

        if (engineType == EngineType.BETTER_MODEL) {
            for (String anim : candidateNames) {
                try {
                    Method m = tracker.getClass().getMethod("animate", String.class);
                    Object res = m.invoke(tracker, anim);
                    if (res instanceof Boolean b && b) return;
                } catch (Throwable ignored) {}
            }
        } else if (engineType == EngineType.MODEL_ENGINE) {
            try {
                Object handler = tracker.getClass().getMethod("getAnimationHandler").invoke(tracker);
                for (String anim : candidateNames) {
                    for (Method m : handler.getClass().getMethods()) {
                        if (m.getName().equals("playAnimation") && m.getParameterCount() == 5) {
                            Object r = m.invoke(handler, anim, 0.2, 0.2, 1.0, true);
                            if (r != null) return;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    public boolean hasExternalModel(UUID entityId) {
        return activeTrackers.containsKey(entityId);
    }

    public void detachModel(UUID entityId) {
        Object tracker = activeTrackers.remove(entityId);
        if (tracker == null) return;
        try {
            if (engineType == EngineType.BETTER_MODEL) {
                tracker.getClass().getMethod("close").invoke(tracker);
            } else if (engineType == EngineType.MODEL_ENGINE) {
                tracker.getClass().getMethod("destroy").invoke(tracker);
            }
        } catch (Throwable ignored) {}
    }

    public void cleanupAll() {
        for (UUID id : new ArrayList<>(activeTrackers.keySet())) {
            detachModel(id);
        }
    }
}
