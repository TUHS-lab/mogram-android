// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Build;

import org.json.JSONArray;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.Utilities;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Расшифровка голосовых и кружков на телефоне (TinyASR). Звук никуда не отправляется. */
public final class LocalAsr {
    private static final int RATE = 16000;
    private static final int MAX_SECONDS = 15 * 60;
    private static long models;

    private LocalAsr() {
    }

    /** Библиотека собрана только под arm64. */
    public static boolean supported() {
        return Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a");
    }

    public static boolean enabled() {
        return supported() && MogramSettings.getInt("voice.recognizer") == 1;
    }

    /** done получает текст на главном потоке; null, если расшифровать не получилось. */
    public static void transcribe(MessageObject message, Utilities.Callback<String> done) {
        final File file = find(message);
        Utilities.globalQueue.postRunnable(() -> {
            String text = null;
            try {
                if (file != null) {
                    text = recognize(decode(file));
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
            final String result = text;
            AndroidUtilities.runOnUIThread(() -> done.run(result));
        });
    }

    private static File find(MessageObject message) {
        String attach = message.messageOwner.attachPath;
        if (attach != null && !attach.isEmpty() && new File(attach).exists()) {
            return new File(attach);
        }
        File file = FileLoader.getInstance(message.currentAccount).getPathToMessage(message.messageOwner);
        return file != null && file.exists() ? file : null;
    }

    private static synchronized String recognize(float[] pcm) throws Exception {
        if (pcm.length == 0) {
            return null;
        }
        if (models == 0) {
            System.loadLibrary("mogasr");
            int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
            models = nativeLoad(asset("asr/en-ru-uk.tzf"), asset("asr/silero_vad.onnx"), threads);
            if (models == 0) {
                return null;
            }
        }
        byte[][] pieces = nativeRecognize(models, pcm);
        if (pieces == null) {
            return null;
        }
        StringBuilder text = new StringBuilder();
        for (byte[] piece : pieces) {
            if (piece == null) {
                continue;
            }
            JSONArray words = new JSONArray(new String(piece, StandardCharsets.UTF_8));
            for (int i = 0; i < words.length(); i++) {
                if (text.length() > 0) {
                    text.append(' ');
                }
                text.append(words.getJSONObject(i).getString("text"));
            }
        }
        return text.toString();
    }

    private static byte[] asset(String name) throws IOException {
        try (InputStream in = ApplicationLoader.applicationContext.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(in.available(), 1 << 16));
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    /** Первая звуковая дорожка файла: моно, 16 кГц, не длиннее 15 минут. */
    private static float[] decode(File file) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(file.getAbsolutePath());
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat track = extractor.getTrackFormat(i);
                String mime = track.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    extractor.selectTrack(i);
                    format = track;
                    break;
                }
            }
            if (format == null) {
                return new float[0];
            }
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();

            int sourceRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            boolean floats = false;
            float[] out = new float[RATE * 30];
            int size = 0;
            // Усредняем все входные отсчёты, попавшие в один выходной.
            double step = (double) sourceRate / RATE, taken = 0, sum = 0, weight = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            int idle = 0;
            while (size < RATE * MAX_SECONDS && idle < 500) {
                if (!inputDone) {
                    int in = codec.dequeueInputBuffer(10000);
                    if (in >= 0) {
                        int read = extractor.readSampleData(codec.getInputBuffer(in), 0);
                        if (read < 0) {
                            codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(in, 0, read, extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }
                int index = codec.dequeueOutputBuffer(info, 10000);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat actual = codec.getOutputFormat();
                    sourceRate = actual.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    channels = actual.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    floats = actual.containsKey(MediaFormat.KEY_PCM_ENCODING)
                            && actual.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT;
                    step = (double) sourceRate / RATE;
                    continue;
                }
                if (index < 0) {
                    idle++;
                    continue;
                }
                idle = 0;
                ByteBuffer buffer = codec.getOutputBuffer(index);
                buffer.position(info.offset).limit(info.offset + info.size);
                ByteBuffer data = buffer.slice().order(ByteOrder.nativeOrder());
                ShortBuffer shorts = floats ? null : data.asShortBuffer();
                int frames = info.size / (floats ? 4 : 2) / Math.max(1, channels);
                for (int f = 0; f < frames && size < RATE * MAX_SECONDS; f++) {
                    float value = 0;
                    for (int c = 0; c < channels; c++) {
                        int at = f * channels + c;
                        value += floats ? data.getFloat(at * 4) : shorts.get(at) / 32768f;
                    }
                    sum += value / channels;
                    weight++;
                    taken++;
                    while (taken >= step && size < RATE * MAX_SECONDS) {
                        if (size == out.length) {
                            out = Arrays.copyOf(out, out.length * 2);
                        }
                        out[size++] = (float) (sum / weight);
                        taken -= step;
                        if (taken < step) {
                            sum = 0;
                            weight = 0;
                        }
                    }
                }
                codec.releaseOutputBuffer(index, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    break;
                }
            }
            return Arrays.copyOf(out, size);
        } finally {
            if (codec != null) {
                codec.release();
            }
            extractor.release();
        }
    }

    private static native long nativeLoad(byte[] asr, byte[] vad, int threads);

    private static native byte[][] nativeRecognize(long models, float[] pcm);
}
