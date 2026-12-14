package com.vltno.timeloop.compat.voicechat;

import java.util.ArrayList;
import java.util.List;

/**
 * Groups recorded voice packets into sentences using only their tick stamps, so nothing has to be
 * decoded until a sentence is actually played.
 */
public final class Sentences {

	// 48 kHz: 50 ms per tick, 20 ms per Opus packet
	private static final int SAMPLES_PER_TICK = 2400;
	private static final int SAMPLES_PER_PACKET = 960;
	/** A pause of at least this many packets (about 100 ms) starts a new sentence. */
	private static final int PAUSE_PACKETS = 5;

	/**
	 * @param startTick tick, within the loop, at which the sentence begins
	 * @param packets   consecutive 20 ms slots: an Opus packet, or null for silence
	 */
	public record Sentence(int startTick, List<byte[]> packets) {}

	private Sentences() {}

	/**
	 * @param frames packets of one recording, in the order they were spoken
	 */
	public static List<Sentence> split(List<TimedAudioFrame> frames) {
		List<Sentence> sentences = new ArrayList<>();
		List<byte[]> packets = null;
		long sentenceStart = 0; // sample position of the current sentence
		long writeHead = 0;     // sample position of the next packet
		int previousTick = 0;

		for (TimedAudioFrame frame : frames) {
			// Packets of the same or next tick are continuous speech and simply follow each other.
			// A skipped tick means the speaker paused, so jump to where this tick starts.
			if (packets == null || frame.tick() > previousTick + 1) {
				long tickStart = frame.tick() * (long) SAMPLES_PER_TICK;
				if (packets == null || tickStart - writeHead >= PAUSE_PACKETS * SAMPLES_PER_PACKET) {
					packets = new ArrayList<>();
					sentences.add(new Sentence(frame.tick(), packets));
					sentenceStart = tickStart;
				}
				writeHead = tickStart;
			}
			previousTick = frame.tick();

			// Fill a short pause with silence.
			while (sentenceStart + (packets.size() + 1L) * SAMPLES_PER_PACKET <= writeHead) {
				packets.add(null);
			}
			packets.add(frame.opus());
			writeHead += SAMPLES_PER_PACKET;
		}
		return sentences;
	}
}
