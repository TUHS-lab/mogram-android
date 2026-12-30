// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import org.telegram.messenger.AndroidUtilities;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Measures TCP handshake latency to Telegram DCs 1..5 on port 443.
 */
public final class DcPingHelper {
    public static final class Datacenter {
        public final int id;
        public final String titleRes;
        public final String ip;

        Datacenter(int id, String titleRes, String ip) {
            this.id = id;
            this.titleRes = titleRes;
            this.ip = ip;
        }
    }

    public static final Datacenter[] DATACENTERS = new Datacenter[] {
        new Datacenter(1, "MogDc1", "149.154.175.53"),
        new Datacenter(2, "MogDc2", "149.154.167.51"),
        new Datacenter(3, "MogDc3", "149.154.175.100"),
        new Datacenter(4, "MogDc4", "149.154.167.91"),
        new Datacenter(5, "MogDc5", "91.108.56.130")
    };

    private static final ExecutorService EXEC = Executors.newFixedThreadPool(5);

    public interface ResultCallback {
        void onResult(int index, int ms);
    }

    private DcPingHelper() {
    }

    public static void pingAll(ResultCallback cb) {
        for (int i = 0; i < DATACENTERS.length; i++) {
            final int idx = i;
            final String ip = DATACENTERS[i].ip;
            EXEC.execute(() -> {
                int ms = -1;
                long t0 = System.nanoTime();
                try (Socket sock = new Socket()) {
                    sock.connect(new InetSocketAddress(ip, 443), 4000);
                    ms = (int) Math.max(1L, (System.nanoTime() - t0) / 1_000_000L);
                } catch (Throwable ignore) {
                    ms = -1;
                }
                final int finalMs = ms;
                AndroidUtilities.runOnUIThread(() -> cb.onResult(idx, finalMs));
            });
        }
    }
}
