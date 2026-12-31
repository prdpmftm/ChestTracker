package red.jackf.chesttracker.impl.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import red.jackf.chesttracker.impl.network.RemoteTakeAreasPayload;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages per-player temporary area selections ({@code pos1} / {@code pos2}) and the server-wide
 * shared list of marked remote-take areas persisted to {@code config/chesttracker-take-areas.json}.
 */
public final class RemoteTakeAreaManager {
    private static final Logger LOGGER = LogManager.getLogger("chesttracker/server");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "chesttracker-take-areas.json";
    private static final Type AREA_LIST_TYPE = new TypeToken<List<TakeArea>>() {}.getType();

    /** Per-player temporary selection corners (isolated per UUID; cleared only on that player's disconnect). */
    private static final Map<UUID, Selection> SELECTIONS = new ConcurrentHashMap<>();

    /** Server-wide shared marked areas keyed by lower-case name. */
    private static final Map<String, TakeArea> AREAS = new LinkedHashMap<>();

    private RemoteTakeAreaManager() {
    }

    public static final class Selection {
        public final String dimension;
        public final BlockPos pos1;
        public final BlockPos pos2;

        public Selection(String dimension, BlockPos pos1, BlockPos pos2) {
            this.dimension = dimension;
            this.pos1 = pos1;
            this.pos2 = pos2;
        }
    }

    public static final class TakeArea {
        public String name;
        public String dimension;
        public int minX;
        public int minY;
        public int minZ;
        public int maxX;
        public int maxY;
        public int maxZ;
        public String creatorUuid;
        public String creatorName;

        public TakeArea() {
        }

        public TakeArea(String name, String dimension, BlockPos a, BlockPos b, UUID creatorUuid, String creatorName) {
            this.name = name;
            this.dimension = dimension;
            this.minX = Math.min(a.getX(), b.getX());
            this.minY = Math.min(a.getY(), b.getY());
            this.minZ = Math.min(a.getZ(), b.getZ());
            this.maxX = Math.max(a.getX(), b.getX());
            this.maxY = Math.max(a.getY(), b.getY());
            this.maxZ = Math.max(a.getZ(), b.getZ());
            this.creatorUuid = creatorUuid.toString();
            this.creatorName = creatorName;
        }

        public boolean contains(String dimensionId, BlockPos pos) {
            if (dimension == null || !dimension.equals(dimensionId)) return false;
            int x = pos.getX();
            int y = pos.getY();
            int z = pos.getZ();
            return x >= minX && x <= maxX
                    && y >= minY && y <= maxY
                    && z >= minZ && z <= maxZ;
        }

        public RemoteTakeAreasPayload.AreaBounds toBounds() {
            String dim = dimension == null ? "" : dimension;
            if (dim.length() > RemoteTakeAreasPayload.MAX_STRING_LEN) {
                dim = dim.substring(0, RemoteTakeAreasPayload.MAX_STRING_LEN);
            }
            return new RemoteTakeAreasPayload.AreaBounds(
                    dim,
                    new BlockPos(minX, minY, minZ),
                    new BlockPos(maxX, maxY, maxZ)
            );
        }

        public String describe() {
            String creator = (creatorName == null || creatorName.isEmpty()) ? "unknown" : creatorName;
            if (minX == maxX && minY == maxY && minZ == maxZ) {
                return String.format("%s [%s] (%d, %d, %d) by %s", name, dimension, minX, minY, minZ, creator);
            }
            return String.format("%s [%s] (%d, %d, %d) -> (%d, %d, %d) by %s",
                    name, dimension, minX, minY, minZ, maxX, maxY, maxZ, creator);
        }
    }

    public record OpResult(boolean success, String message) {}

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
    }

    public static synchronized void load() {
        AREAS.clear();
        Path file = path();
        if (!Files.exists(file)) {
            save();
            return;
        }
        try {
            List<TakeArea> loaded = GSON.fromJson(Files.readString(file), AREA_LIST_TYPE);
            if (loaded != null) {
                for (TakeArea area : loaded) {
                    if (area == null || area.name == null || area.name.isBlank() || area.dimension == null || area.dimension.isBlank()) {
                        continue;
                    }
                    // Normalize min/max in case edited manually on disk
                    int nx = Math.min(area.minX, area.maxX), xx = Math.max(area.minX, area.maxX);
                    int ny = Math.min(area.minY, area.maxY), xy = Math.max(area.minY, area.maxY);
                    int nz = Math.min(area.minZ, area.maxZ), xz = Math.max(area.minZ, area.maxZ);
                    area.minX = nx; area.maxX = xx;
                    area.minY = ny; area.maxY = xy;
                    area.minZ = nz; area.maxZ = xz;
                    AREAS.put(normalizeKey(area.name), area);
                }
            }
            LOGGER.info("Loaded {} remote-take area(s) from {}", AREAS.size(), file);
        } catch (Exception e) {
            LOGGER.error("Failed to read {}, starting with empty remote-take areas", file, e);
        }
    }

    public static synchronized void save() {
        try {
            Path file = path();
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(new ArrayList<>(AREAS.values())));
        } catch (IOException e) {
            LOGGER.error("Failed to save remote-take areas", e);
        }
    }

    public static OpResult setPos1(ServerPlayer player, BlockPos pos) {
        String dim = dimensionId(player.level().dimension());
        BlockPos immutable = pos.immutable();
        Selection prev = SELECTIONS.get(player.getUUID());
        BlockPos keptPos2 = (prev != null && dim.equals(prev.dimension)) ? prev.pos2 : null;
        SELECTIONS.put(player.getUUID(), new Selection(dim, immutable, keptPos2));
        return new OpResult(true, String.format("已设置 pos1: [%s] (%d, %d, %d)", dim, immutable.getX(), immutable.getY(), immutable.getZ()));
    }

    public static OpResult setPos2(ServerPlayer player, BlockPos pos) {
        String dim = dimensionId(player.level().dimension());
        BlockPos immutable = pos.immutable();
        Selection prev = SELECTIONS.get(player.getUUID());
        if (prev != null && prev.pos1 != null && !dim.equals(prev.dimension)) {
            return new OpResult(false, String.format(
                    "pos2 与 pos1 不在同一维度（pos1 在 %s，当前在 %s），已拒绝且保留原选点",
                    prev.dimension, dim));
        }
        BlockPos keptPos1 = prev != null ? prev.pos1 : null;
        SELECTIONS.put(player.getUUID(), new Selection(dim, keptPos1, immutable));
        return new OpResult(true, String.format("已设置 pos2: [%s] (%d, %d, %d)", dim, immutable.getX(), immutable.getY(), immutable.getZ()));
    }

    public static void clearSelection(UUID playerUuid) {
        SELECTIONS.remove(playerUuid);
    }

    public static synchronized OpResult addArea(ServerPlayer player, String name) {
        if (name == null || name.isBlank()) {
            return new OpResult(false, "区域名称不能为空");
        }
        String key = normalizeKey(name);
        if (AREAS.containsKey(key)) {
            TakeArea existing = AREAS.get(key);
            return new OpResult(false, String.format("区域名称 '%s' 已存在（创建者: %s），请更换名称",
                    existing.name, existing.creatorName == null ? "unknown" : existing.creatorName));
        }
        Selection sel = SELECTIONS.get(player.getUUID());
        if (sel == null || sel.pos1 == null || sel.pos2 == null) {
            return new OpResult(false, "请先使用 /chesttracker area pos1 与 /chesttracker area pos2 选定两个对角点");
        }
        TakeArea area = new TakeArea(name.trim(), sel.dimension, sel.pos1, sel.pos2, player.getUUID(), player.getName().getString());
        AREAS.put(key, area);
        save();
        return new OpResult(true, "已添加取物区域: " + area.describe());
    }

    public static synchronized OpResult addPoint(ServerPlayer player, String name, BlockPos pos) {
        if (name == null || name.isBlank()) {
            return new OpResult(false, "区域名称不能为空");
        }
        String key = normalizeKey(name);
        if (AREAS.containsKey(key)) {
            TakeArea existing = AREAS.get(key);
            return new OpResult(false, String.format("区域名称 '%s' 已存在（创建者: %s），请更换名称",
                    existing.name, existing.creatorName == null ? "unknown" : existing.creatorName));
        }
        String dim = dimensionId(player.level().dimension());
        BlockPos immutable = pos.immutable();
        TakeArea area = new TakeArea(name.trim(), dim, immutable, immutable, player.getUUID(), player.getName().getString());
        AREAS.put(key, area);
        save();
        return new OpResult(true, "已添加单点取物区域: " + area.describe());
    }

    public static synchronized OpResult removeArea(String name) {
        if (name == null || name.isBlank()) {
            return new OpResult(false, "请指定要删除的区域名称");
        }
        TakeArea removed = AREAS.remove(normalizeKey(name));
        if (removed == null) {
            return new OpResult(false, "未找到名为 '" + name + "' 的取物区域");
        }
        save();
        return new OpResult(true, "已删除取物区域: " + removed.name);
    }

    public static synchronized int clearAreas() {
        int count = AREAS.size();
        AREAS.clear();
        save();
        return count;
    }

    public static synchronized List<TakeArea> listAreas() {
        return new ArrayList<>(AREAS.values());
    }

    public static synchronized List<String> areaNames() {
        List<String> names = new ArrayList<>(AREAS.size());
        for (TakeArea area : AREAS.values()) names.add(area.name);
        return names;
    }

    public static synchronized boolean isEmpty() {
        return AREAS.isEmpty();
    }

    public static synchronized boolean contains(ResourceKey<Level> dimension, BlockPos pos) {
        if (AREAS.isEmpty() || dimension == null || pos == null) return false;
        String dimId = dimensionId(dimension);
        for (TakeArea area : AREAS.values()) {
            if (area.contains(dimId, pos)) return true;
        }
        return false;
    }

    public static synchronized RemoteTakeAreasPayload buildPayload(ServerLimitsConfig config) {
        if (!config.remoteTakeEnabled) {
            return RemoteTakeAreasPayload.empty();
        }
        int range = config.remoteTakeMaxRangeBlocks > 0 ? config.remoteTakeMaxRangeBlocks : 6 * 16;

        List<String> blocked = new ArrayList<>();
        if (config.remoteTakeBlockedBlocks != null) {
            for (String id : config.remoteTakeBlockedBlocks) {
                if (id == null || id.isEmpty()) continue;
                String clamped = id.length() > RemoteTakeAreasPayload.MAX_STRING_LEN
                        ? id.substring(0, RemoteTakeAreasPayload.MAX_STRING_LEN) : id;
                blocked.add(clamped);
                if (blocked.size() >= RemoteTakeAreasPayload.MAX_BLOCKED_BLOCKS) break;
            }
        }

        List<RemoteTakeAreasPayload.AreaBounds> bounds = new ArrayList<>(Math.min(AREAS.size(), RemoteTakeAreasPayload.MAX_AREAS));
        Collection<TakeArea> snapshot = AREAS.values();
        for (TakeArea area : snapshot) {
            bounds.add(area.toBounds());
            if (bounds.size() >= RemoteTakeAreasPayload.MAX_AREAS) break;
        }

        return new RemoteTakeAreasPayload(true, range, List.copyOf(blocked), List.copyOf(bounds));
    }

    private static String normalizeKey(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }

    public static String dimensionId(ResourceKey<Level> dimension) {
        return dimension.identifier().toString();
    }
}
