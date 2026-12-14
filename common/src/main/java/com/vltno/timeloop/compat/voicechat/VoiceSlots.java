package com.vltno.timeloop.compat.voicechat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/**
 * A fixed pool of voice slots shared by all ghosts.
 * <p>
 * The voice chat client keeps one audio source per channel ID for 30 seconds after its last packet,
 * so a new channel for every burst of speech eventually exhausts the client's audio sources.
 * Each slot keeps its channels and reuses them, which bounds the number of IDs a client ever sees.
 * <p>
 * Not thread safe: use from the server thread only.
 *
 * @param <C> the channel type
 */
public final class VoiceSlots<C> {

    /** How much closer (in blocks) a voice must be to take over a busy slot. Avoids constant swapping. */
    private static final double EVICTION_MARGIN = 4.0;

    public static final class Slot<C> {
        private final Map<Object, C> channels = new HashMap<>();
        private BooleanSupplier playing = () -> false;
        private Runnable stop = () -> {};
        private DoubleSupplier distance = () -> 0;
        private boolean evicted;

        /**
         * The channel of this kind belonging to this slot, created on first use and reused afterwards.
         */
        public C channel(Object kind, Supplier<C> create) {
            return channels.computeIfAbsent(kind, k -> create.get());
        }

        /**
         * Marks the slot as busy for as long as {@code playing} returns true.
         */
        public void occupy(BooleanSupplier playing, Runnable stop, DoubleSupplier distance) {
            this.playing = playing;
            this.stop = stop;
            this.distance = distance;
            this.evicted = false;
        }
    }

    private final List<Slot<C>> slots = new ArrayList<>();

    public VoiceSlots(int size) {
        for (int i = 0; i < size; i++) slots.add(new Slot<>());
    }

    /**
     * @return a slot nothing is playing on, or null if all are busy
     */
    public Slot<C> findFree() {
        for (Slot<C> slot : slots) {
            if (!slot.playing.getAsBoolean()) return slot;
        }
        return null;
    }

    /**
     * Stops the voice farthest from any listener if it is clearly farther than {@code distance}.
     * The slot only becomes free once that playback has actually ended.
     *
     * @return true if a voice was stopped, so it is worth asking for a slot again shortly
     */
    public boolean evictFartherThan(double distance) {
        Slot<C> farthest = null;
        double farthestDistance = distance + EVICTION_MARGIN;
        for (Slot<C> slot : slots) {
            if (slot.evicted || !slot.playing.getAsBoolean()) continue;
            double slotDistance = slot.distance.getAsDouble();
            if (slotDistance > farthestDistance) {
                farthest = slot;
                farthestDistance = slotDistance;
            }
        }
        if (farthest == null) return false;
        farthest.evicted = true;
        farthest.stop.run();
        return true;
    }

    /** Forgets all channels. Call when the voice chat server they belong to goes away. */
    public void clear() {
        for (int i = 0; i < slots.size(); i++) slots.set(i, new Slot<>());
    }
}
