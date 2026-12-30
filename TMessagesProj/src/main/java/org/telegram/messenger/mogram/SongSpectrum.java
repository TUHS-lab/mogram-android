package org.telegram.messenger.mogram;

import java.util.Arrays;

/** Nine bands shared with the desktop player, indexed by audio-sink presentation time. */
public final class SongSpectrum {
    public static final int BANDS = 9;
    private static final int[] PROBES = {
        48, 78, 110, 150, 210, 290, 390, 530, 730, 980, 1350, 1800, 2450, 3250, 4400, 5900, 8000, 11500
    };
    private static volatile int listeners;

    private SongSpectrum() {}

    public static synchronized void listen(boolean on) {
        listeners = Math.max(0, listeners + (on ? 1 : -1));
    }

    public static boolean wanted() { return listeners > 0; }

    public static final class Timeline {
        private final float[][] history = new float[96][BANDS];
        private final long[] timesUs = new long[history.length];
        private final float[] levels = new float[BANDS];
        private final double[] peaks = new double[BANDS];
        private final double[] coefficients = new double[PROBES.length];
        private volatile long cursorUs = Long.MIN_VALUE;
        private int rate, head, size;

        public void setCursor(long positionUs) { cursorUs = positionUs; }

        public synchronized void clear() {
            size = 0;
            head = 0;
            cursorUs = Long.MIN_VALUE;
            Arrays.fill(peaks, 0);
            Arrays.fill(levels, 0);
        }

        public void publish(float[] pcm, int sampleRate, long centerUs) {
            if (sampleRate <= 0 || pcm.length == 0) return;
            if (rate != sampleRate) {
                rate = sampleRate;
                for (int i = 0; i < coefficients.length; i++) {
                    coefficients[i] = 2 * Math.cos(2 * Math.PI * PROBES[i] / rate);
                }
            }
            synchronized (this) {
                for (int band = 0; band < BANDS; band++) {
                    double energy = 0;
                    for (int probe = 2 * band; probe < 2 * band + 2; probe++) {
                        if (2 * PROBES[probe] >= rate) continue;
                        double coefficient = coefficients[probe];
                        double previous = 0, current = 0;
                        for (float sample : pcm) {
                            double next = sample + coefficient * current - previous;
                            previous = current;
                            current = next;
                        }
                        energy += Math.sqrt(Math.max(0,
                                current * current + previous * previous - coefficient * current * previous)) / pcm.length;
                    }
                    peaks[band] = Math.max(energy, peaks[band] * .985);
                    float target = (float) Math.min(1, energy / Math.max(peaks[band], .009));
                    float response = target > levels[band] ? .859392f : .29404f;
                    levels[band] += (target - levels[band]) * response;
                    history[head][band] = levels[band];
                }
                timesUs[head] = centerUs;
                head = (head + 1) % history.length;
                size = Math.min(history.length, size + 1);
            }
        }

        public synchronized boolean sample(float[] out) {
            long cursor = cursorUs;
            if (cursor == Long.MIN_VALUE || size == 0) return false;
            int after = -1;
            for (int i = 1; i <= size; i++) {
                int idx = (head + history.length - i) % history.length;
                long delta = cursor - timesUs[idx];
                if (delta < 0) {
                    after = idx;
                    continue;
                }
                if (delta > 90_000) return false;
                if (after >= 0 && timesUs[after] > timesUs[idx]) {
                    float fraction = (float) delta / (timesUs[after] - timesUs[idx]);
                    for (int band = 0; band < BANDS; band++) {
                        out[band] = history[idx][band] + fraction * (history[after][band] - history[idx][band]);
                    }
                } else {
                    System.arraycopy(history[idx], 0, out, 0, BANDS);
                }
                return true;
            }
            return false;
        }
    }
}
