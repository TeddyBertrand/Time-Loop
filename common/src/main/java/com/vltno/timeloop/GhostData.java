package com.vltno.timeloop;

import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.stats.ServerStatsCounter;
import net.mt1006.mocap.utils.FakePlayer;

import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Frees what Minecraft keeps for ghosts that are gone.
 * <p>
 * Every ghost is a player with a new random ID, and creating a player makes the server cache a
 * statistics record and an advancement tracker under that ID. They are only dropped when a player
 * disconnects, which a ghost never does, so without this they pile up for as long as the server runs.
 */
public final class GhostData {

	/** Ghosts seen spawning whose records have not been freed yet. */
	private static final Set<UUID> ghosts = new HashSet<>();

	private GhostData() {}

	/** Notes the ghosts currently in the world. Call right after starting playback. */
	public static void track() {
		for (ServerLevel level : TimeLoop.server.getAllLevels()) {
			for (ServerPlayer player : level.players()) {
				if (player instanceof FakePlayer) ghosts.add(player.getUUID());
			}
		}
	}

	/** Frees the records of tracked ghosts that are no longer in the world. */
	public static void release() {
		Set<UUID> gone = new HashSet<>(ghosts);
		for (ServerLevel level : TimeLoop.server.getAllLevels()) {
			for (ServerPlayer player : level.players()) gone.remove(player.getUUID());
		}
		if (gone.isEmpty()) return;

		for (Map<?, ?> map : playerListMaps()) {
			for (UUID id : gone) {
				Object record = map.get(id);
				if (record instanceof PlayerAdvancements advancements) {
					advancements.stopListening();
					map.remove(id);
				} else if (record instanceof ServerStatsCounter) {
					map.remove(id);
				}
			}
		}
		ghosts.removeAll(gone);
	}

	/** Number of advancement trackers the server is holding, for the performance log. */
	public static int recordCount() {
		int count = 0;
		for (Map<?, ?> map : playerListMaps()) {
			for (Object value : map.values()) {
				if (value instanceof PlayerAdvancements) count++;
			}
		}
		return count;
	}

	/**
	 * The maps held by the server's player list. They are private and their names differ between a
	 * development build and the released game, so they are found by type and told apart by content.
	 */
	private static Iterable<Map<?, ?>> playerListMaps() {
		Set<Map<?, ?>> maps = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		PlayerList playerList = TimeLoop.server.getPlayerList();
		for (Field field : PlayerList.class.getDeclaredFields()) {
			if (!Map.class.isAssignableFrom(field.getType())) continue;
			try {
				field.setAccessible(true);
				if (field.get(playerList) instanceof Map<?, ?> map) maps.add(map);
			} catch (ReflectiveOperationException | RuntimeException e) {
				TimeLoop.LOOP_LOGGER.warn("Cannot read a player list map", e);
			}
		}
		return maps;
	}
}
