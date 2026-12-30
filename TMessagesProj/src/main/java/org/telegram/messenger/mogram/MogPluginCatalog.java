// This file is part of Mogram. SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.io.InputStream;
import java.io.IOException;
import java.net.URL;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.AndroidUtilities;
import org.json.JSONObject;

public final class MogPluginCatalog {
    private static final String BASE = "https://raw.githubusercontent.com/TUHS-lab/mogram-plugins/main/";

    public static final class Entry {
        public final String id, version;
        private final String hash;
        private final int length;

        private Entry(String id, String version, int length, String hash) {
            this.id = id;
            this.version = version;
            this.hash = hash;
            this.length = length;
        }

        public void fetch(java.util.function.Consumer<JSONObject> done) {
            Utilities.globalQueue.postRunnable(() -> {
                HttpsURLConnection http = null;
                try {
                    http = (HttpsURLConnection) new URL(BASE + id + ".plugin").openConnection();
                    http.setInstanceFollowRedirects(false);
                    http.setConnectTimeout(8000);
                    http.setReadTimeout(10000);
                    if (http.getResponseCode() != 200) throw new IOException();
                    byte[] data = new byte[length];
                    try (InputStream stream = http.getInputStream()) {
                        int offset = 0;
                        while (offset < length) {
                            int n = stream.read(data, offset, length - offset);
                            if (n <= 0) throw new IOException();
                            offset += n;
                        }
                        if (stream.read() != -1) throw new IOException();
                    }
                    byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
                    for (int i = 0; i < digest.length; i++) {
                        if ((digest[i] & 255) != Integer.parseInt(hash.substring(i * 2, i * 2 + 2), 16)) throw new IOException();
                    }
                    MogPlugins.inspect(new String(data, StandardCharsets.UTF_8), done);
                } catch (Exception problem) {
                    AndroidUtilities.runOnUIThread(() -> done.accept(null));
                } finally {
                    if (http != null) http.disconnect();
                }
            });
        }
    }

    // Snapshot of the signed desktop catalog. New versions require compatibility review.
    public static final Entry[] ENTRIES = {
        new Entry("quick_phrases", "1.0.0", 1234, "8dfb805d0c429c914db3019dd94681c7865e7241194c48bd41818dedd880b525"),
        new Entry("random_picker", "1.0.0", 1524, "d1ce7b0f115615024f290a37765fcddacdc7e95e88d4365b5b4ad2baed178296"),
        new Entry("text_tools", "1.0.0", 1415, "b54664a1a7628efee44470065207da89c82806dfe2b093f3d904ef1726e4b9b0"),
    };
}
