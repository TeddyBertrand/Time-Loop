package com.vltno.timeloop;

import com.vltno.timeloop.compat.VoicechatCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * Appends performance samples to {@code <world>/timeloop_perf.csv} while a loop runs:
 * one "sample" row every {@value #SAMPLE_INTERVAL_TICKS} ticks and one "loop" row per loop change.
 * <p>
 * Voice figures describe what the server sends; the client's audio sources are not visible from here.
 */
public final class PerfLog {

	private static final int SAMPLE_INTERVAL_TICKS = 100;
	private static final String FILE_NAME = "timeloop_perf.csv";
	private static final String HEADER = "time,event,iteration,tick,mspt_avg,mspt_max,heap_used_mb,heap_max_mb,"
			+ "loaded_chunks,entities,item_entities,real_players,ghost_players,"
			+ "voice_pending,voice_playing,voice_channels_opened,voice_decoded_mb,voice_skipped,"
			+ "loop_save_ms,loop_playback_ms,loop_total_ms\n";

	private static int ticksSinceSample;

	private PerfLog() {}

	public static void onTick() {
		if (++ticksSinceSample < SAMPLE_INTERVAL_TICKS) return;
		ticksSinceSample = 0;
		write("sample", ",,");
	}

	public static void onLoopChange(long saveNanos, long playbackNanos, long totalNanos) {
		write("loop", String.format(Locale.ROOT, "%.1f,%.1f,%.1f",
				saveNanos / 1e6, playbackNanos / 1e6, totalNanos / 1e6));
	}

	private static void write(String event, String loopColumns) {
		// Measuring must never break the loop itself.
		try {
			long chunks = 0;
			int entities = 0;
			int items = 0;
			int realPlayers = TimeLoop.server.getPlayerList().getPlayers().size();
			int levelPlayers = 0;
			for (ServerLevel level : TimeLoop.server.getAllLevels()) {
				chunks += level.getChunkSource().getLoadedChunksCount();
				for (ServerPlayer ignored : level.players()) levelPlayers++;
				for (Entity entity : level.getAllEntities()) {
					entities++;
					if (entity instanceof ItemEntity) items++;
				}
			}

			long maxTickNanos = 0;
			for (long nanos : TimeLoop.server.getTickTimesNanos()) {
				maxTickNanos = Math.max(maxTickNanos, nanos);
			}

			Runtime runtime = Runtime.getRuntime();
			long[] voice = VoicechatCompat.perfStats();

			String row = String.format(Locale.ROOT,
					"%s,%s,%d,%d,%.1f,%.1f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%.1f,%d,%s%n",
					LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS), event,
					TimeLoop.loopIteration, TimeLoop.tickCounter,
					TimeLoop.server.getAverageTickTimeNanos() / 1e6, maxTickNanos / 1e6,
					(runtime.totalMemory() - runtime.freeMemory()) >> 20, runtime.maxMemory() >> 20,
					chunks, entities, items, realPlayers, Math.max(0, levelPlayers - realPlayers),
					voice[0], voice[1], voice[2], voice[3] / 1048576.0, voice[4],
					loopColumns);

			Path file = TimeLoop.worldFolder.resolve(FILE_NAME);
			if (!Files.exists(file)) {
				Files.writeString(file, HEADER, StandardCharsets.UTF_8);
			}
			Files.writeString(file, row, StandardCharsets.UTF_8, StandardOpenOption.APPEND);
		} catch (IOException | RuntimeException e) {
			TimeLoop.LOOP_LOGGER.warn("Failed to write performance sample", e);
		}
	}
}
