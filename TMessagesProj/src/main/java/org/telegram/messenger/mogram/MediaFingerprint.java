// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure-Java media container fingerprint parser matching Desktop mogram_media_fingerprint.cpp.
 * Infers sender platform from Ogg Opus voice tags or MP4 box signatures.
 */
public final class MediaFingerprint {
    private static final int MAX_OGG_PREFIX = 256 * 1024;
    private static final int MAX_PACKET = 65536;
    private static final Pattern LAVF_PATTERN = Pattern.compile("^Lavf[0-9]+\\.[0-9]+\\.[0-9]+$");

    private MediaFingerprint() {
    }

    public static final class OggVoiceInfo {
        public final int sampleRate;
        public final String vendor;
        public final String platform;

        public OggVoiceInfo(int sampleRate, String vendor, String platform) {
            this.sampleRate = sampleRate;
            this.vendor = vendor != null ? vendor : "";
            this.platform = platform != null ? platform : "";
        }
    }

    public interface SeekableSource {
        long length() throws IOException;
        long position() throws IOException;
        void seek(long pos) throws IOException;
        int read(byte[] dst, int off, int len) throws IOException;
    }

    public static final class ByteArraySource implements SeekableSource {
        private final byte[] data;
        private int pos = 0;

        public ByteArraySource(byte[] data) {
            this.data = data != null ? data : new byte[0];
        }

        @Override
        public long length() {
            return data.length;
        }

        @Override
        public long position() {
            return pos;
        }

        @Override
        public void seek(long p) throws IOException {
            if (p < 0 || p > data.length) {
                throw new IOException("seek out of bounds");
            }
            pos = (int) p;
        }

        @Override
        public int read(byte[] dst, int off, int len) {
            int avail = data.length - pos;
            if (avail <= 0) {
                return -1;
            }
            int n = Math.min(avail, len);
            System.arraycopy(data, pos, dst, off, n);
            pos += n;
            return n;
        }
    }

    public static final class FileSource implements SeekableSource {
        private final RandomAccessFile raf;
        private final long len;

        public FileSource(RandomAccessFile raf) throws IOException {
            this.raf = raf;
            this.len = raf.length();
        }

        @Override
        public long length() {
            return len;
        }

        @Override
        public long position() throws IOException {
            return raf.getFilePointer();
        }

        @Override
        public void seek(long pos) throws IOException {
            raf.seek(pos);
        }

        @Override
        public int read(byte[] dst, int off, int len) throws IOException {
            return raf.read(dst, off, len);
        }
    }

    private static long u32le(byte[] data, int at) {
        return (data[at] & 0xffL)
            | ((data[at + 1] & 0xffL) << 8)
            | ((data[at + 2] & 0xffL) << 16)
            | ((data[at + 3] & 0xffL) << 24);
    }

    private static long u32be(byte[] data, int at) {
        return ((data[at] & 0xffL) << 24)
            | ((data[at + 1] & 0xffL) << 16)
            | ((data[at + 2] & 0xffL) << 8)
            | (data[at + 3] & 0xffL);
    }

    private static int u16be(byte[] data, int at) {
        return ((data[at] & 0xff) << 8) | (data[at + 1] & 0xff);
    }

    private static boolean startsWith(byte[] buf, int len, String ascii) {
        if (len < ascii.length()) {
            return false;
        }
        for (int i = 0; i < ascii.length(); i++) {
            if ((buf[i] & 0xff) != ascii.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchBytes(byte[] data, int offset, String ascii) {
        if (offset + ascii.length() > data.length) {
            return false;
        }
        for (int i = 0; i < ascii.length(); i++) {
            if ((data[offset + i] & 0xff) != ascii.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    public static OggVoiceInfo inspectVoiceOgg(byte[] bytes) {
        if (bytes == null || bytes.length < 27) {
            return new OggVoiceInfo(0, "", "");
        }
        byte[] packet = new byte[MAX_PACKET];
        int packetLen = 0;
        int offset = 0;
        long serial = 0;
        long sequence = 0;
        boolean head = false;
        boolean continued = false;
        int sampleRate = 0;
        int limit = Math.min(MAX_OGG_PREFIX, bytes.length);

        while (offset + 27 <= limit) {
            if (!matchBytes(bytes, offset, "OggS") || bytes[offset + 4] != 0) {
                return new OggVoiceInfo(sampleRate, "", "");
            }
            int flags = bytes[offset + 5] & 0xff;
            long pageSerial = u32le(bytes, offset + 14);
            long pageSequence = u32le(bytes, offset + 18);
            if ((flags & ~7) != 0 || ((flags & 1) != 0) != continued) {
                return new OggVoiceInfo(sampleRate, "", "");
            }
            if (offset == 0) {
                if (flags != 2 || pageSequence != 0) {
                    return new OggVoiceInfo(sampleRate, "", "");
                }
                serial = pageSerial;
            } else if ((flags & 2) != 0 || pageSerial != serial || pageSequence != sequence) {
                return new OggVoiceInfo(sampleRate, "", "");
            }
            sequence = pageSequence + 1;
            int count = bytes[offset + 26] & 0xff;
            int table = offset + 27;
            offset = table + count;
            if (offset > limit) {
                return new OggVoiceInfo(sampleRate, "", "");
            }
            for (int i = 0; i < count; i++) {
                int segLen = bytes[table + i] & 0xff;
                if (offset + segLen > limit || packetLen + segLen > MAX_PACKET) {
                    return new OggVoiceInfo(sampleRate, "", "");
                }
                System.arraycopy(bytes, offset, packet, packetLen, segLen);
                packetLen += segLen;
                offset += segLen;
                continued = (segLen == 255);
                if (continued) {
                    continue;
                }
                if (!head) {
                    if (packetLen < 19
                        || !startsWith(packet, packetLen, "OpusHead")
                        || (packet[8] & 0xff) > 15
                        || packet[9] == 0) {
                        return new OggVoiceInfo(0, "", "");
                    }
                    sampleRate = (int) u32le(packet, 12);
                    head = true;
                    packetLen = 0;
                    continue;
                }
                if (packetLen < 16 || !startsWith(packet, packetLen, "OpusTags")) {
                    return new OggVoiceInfo(sampleRate, "", "");
                }
                long vendorSize = u32le(packet, 8);
                if (vendorSize > 512 || vendorSize > (packetLen - 16)) {
                    return new OggVoiceInfo(sampleRate, "", "");
                }
                int pos = (int) (12 + vendorSize);
                long comments = u32le(packet, pos);
                pos += 4;
                if (comments > (packetLen - pos) / 4L) {
                    return new OggVoiceInfo(sampleRate, "", "");
                }
                for (long c = 0; c < comments; c++) {
                    if (pos + 4 > packetLen) {
                        return new OggVoiceInfo(sampleRate, "", "");
                    }
                    long cSize = u32le(packet, pos);
                    pos += 4;
                    if (cSize > packetLen - pos) {
                        return new OggVoiceInfo(sampleRate, "", "");
                    }
                    pos += (int) cSize;
                }
                String vendor = new String(packet, 12, (int) vendorSize, StandardCharsets.UTF_8);
                return new OggVoiceInfo(sampleRate, vendor, classifyVoiceVendor(vendor));
            }
            if ((flags & 4) != 0) {
                break;
            }
        }
        return new OggVoiceInfo(sampleRate, "", "");
    }

    public static String voicePlatform(byte[] prefix) {
        return inspectVoiceOgg(prefix).platform;
    }

    public static String classifyVoiceVendor(String vendor) {
        if (vendor == null || vendor.isEmpty()) {
            return "";
        }
        if ("libopus unknown".equals(vendor)) {
            return "Telegram X";
        }
        if ("libopus 1.3.1-fixed".equals(vendor)) {
            return "macOS";
        }
        if ("telegram-web-a".equals(vendor)) {
            return "Web A";
        }
        if ("tweb".equals(vendor)) {
            return "Web K";
        }
        if ("libopus 1.5.1".equals(vendor)) {
            return "iOS";
        }
        if ("libopus unknown-fixed".equals(vendor)) {
            return "Android";
        }
        if (LAVF_PATTERN.matcher(vendor).matches()) {
            return "Desktop";
        }
        return "";
    }

    private static final class Track {
        String type = "";
        String name = "";
        String language = null;
        boolean media = false;
    }

    private static final class Mp4 {
        String major = "";
        long minor = 0;
        final List<String> brands = new ArrayList<>();
        Track video = new Track();
        Track audio = new Track();
        String encoder = "";
        boolean hasEncoder = false;
        boolean movie = false;
        boolean fragmented = false;
        int boxes = 0;
    }

    private static boolean readExact(SeekableSource src, byte[] dst, int len) throws IOException {
        int off = 0;
        while (off < len) {
            int n = src.read(dst, off, len - off);
            if (n <= 0) {
                return false;
            }
            off += n;
        }
        return true;
    }

    private static boolean readBoxes(SeekableSource src, long end, String parent, Track track, Mp4 res, int depth) throws IOException {
        if (depth > 12) {
            return false;
        }
        byte[] hdr = new byte[8];
        while (src.position() < end) {
            long start = src.position();
            if (end - start < 8 || ++res.boxes > 4096) {
                return false;
            }
            if (!readExact(src, hdr, 8)) {
                return false;
            }
            long size = u32be(hdr, 0);
            String type = new String(hdr, 4, 4, StandardCharsets.ISO_8859_1);
            long headerSize = 8;
            if (size == 1) {
                byte[] ext = new byte[8];
                if (end - start < 16 || !readExact(src, ext, 8)) {
                    return false;
                }
                size = ((u32be(ext, 0)) << 32) | (u32be(ext, 4) & 0xffffffffL);
                headerSize = 16;
            } else if (size == 0) {
                size = end - start;
            }
            if (size < headerSize || size > (end - start)) {
                return false;
            }
            long till = start + size;
            long payload = size - headerSize;

            if ("ftyp".equals(type) && parent.isEmpty()) {
                if (!res.major.isEmpty() || payload < 8 || payload > 256 || (payload % 4) != 0) {
                    return false;
                }
                byte[] bytes = new byte[(int) payload];
                if (!readExact(src, bytes, (int) payload)) {
                    return false;
                }
                res.major = new String(bytes, 0, 4, StandardCharsets.ISO_8859_1);
                res.minor = u32be(bytes, 4);
                for (int at = 8; at < bytes.length; at += 4) {
                    res.brands.add(new String(bytes, at, 4, StandardCharsets.ISO_8859_1));
                }
            } else if ("moov".equals(type) && parent.isEmpty()) {
                if (res.movie) {
                    return false;
                }
                res.movie = true;
                if (!readBoxes(src, till, type, null, res, depth + 1)) {
                    return false;
                }
            } else if ("trak".equals(type) && "moov".equals(parent)) {
                Track parsed = new Track();
                if (!readBoxes(src, till, type, parsed, res, depth + 1)) {
                    return false;
                }
                if ("vide".equals(parsed.type)) {
                    if (!res.video.type.isEmpty()) {
                        return false;
                    }
                    res.video = parsed;
                } else if ("soun".equals(parsed.type)) {
                    if (!res.audio.type.isEmpty()) {
                        return false;
                    }
                    res.audio = parsed;
                }
            } else if ("mdia".equals(type) && "trak".equals(parent) && track != null) {
                if (track.media) {
                    return false;
                }
                track.media = true;
                if (!readBoxes(src, till, type, track, res, depth + 1)) {
                    return false;
                }
            } else if ("hdlr".equals(type) && "mdia".equals(parent) && track != null) {
                if (!track.type.isEmpty() || payload < 24 || payload > 256) {
                    return false;
                }
                byte[] bytes = new byte[(int) payload];
                if (!readExact(src, bytes, (int) payload) || u32be(bytes, 0) != 0) {
                    return false;
                }
                track.type = new String(bytes, 8, 4, StandardCharsets.ISO_8859_1);
                int endZero = bytes.length;
                for (int i = 24; i < bytes.length; i++) {
                    if (bytes[i] == 0) {
                        endZero = i;
                        break;
                    }
                }
                track.name = new String(bytes, 24, endZero - 24, StandardCharsets.UTF_8);
            } else if ("mdhd".equals(type) && "mdia".equals(parent) && track != null) {
                if (track.language != null || payload < 24) {
                    return false;
                }
                byte[] ver = new byte[4];
                if (!readExact(src, ver, 4)) {
                    return false;
                }
                long vword = u32be(ver, 0);
                if (vword != 0 && vword != 0x01000000L) {
                    return false;
                }
                int offset = (ver[0] != 0) ? 32 : 20;
                if (payload < offset + 4) {
                    return false;
                }
                src.seek(start + headerSize + offset);
                byte[] lb = new byte[2];
                if (!readExact(src, lb, 2)) {
                    return false;
                }
                int packed = u16be(lb, 0);
                track.language = String.valueOf((char) (((packed >> 10) & 31) + 96))
                    + (char) (((packed >> 5) & 31) + 96)
                    + (char) ((packed & 31) + 96);
            } else if (("udta".equals(type) && "moov".equals(parent))
                || ("ilst".equals(type) && "meta".equals(parent))
                || ("\u00a9too".equals(type) && "ilst".equals(parent))) {
                if (!readBoxes(src, till, type, null, res, depth + 1)) {
                    return false;
                }
            } else if ("meta".equals(type) && ("udta".equals(parent) || "moov".equals(parent))) {
                byte[] fullbox = new byte[4];
                if (payload < 4 || !readExact(src, fullbox, 4) || u32be(fullbox, 0) != 0
                    || !readBoxes(src, till, type, null, res, depth + 1)) {
                    return false;
                }
            } else if ("data".equals(type) && "\u00a9too".equals(parent)) {
                if (res.hasEncoder || payload < 8 || payload > 1024) {
                    return false;
                }
                byte[] bytes = new byte[(int) payload];
                if (!readExact(src, bytes, (int) payload) || u32be(bytes, 0) != 1) {
                    return false;
                }
                res.encoder = new String(bytes, 8, bytes.length - 8, StandardCharsets.UTF_8);
                res.hasEncoder = true;
            } else if ("mvex".equals(type) || "moof".equals(type)) {
                res.fragmented = true;
            }
            src.seek(till);
        }
        return src.position() == end;
    }

    private static boolean brandsEqual(List<String> actual, String... expected) {
        if (actual.size() != expected.length) {
            return false;
        }
        Set<String> act = new HashSet<>(actual);
        return act.containsAll(Arrays.asList(expected));
    }

    public static String roundVideoPlatform(SeekableSource src) {
        if (src == null) {
            return "";
        }
        try {
            long len = src.length();
            if (len < 8) {
                return "";
            }
            src.seek(0);
            Mp4 res = new Mp4();
            if (!readBoxes(src, len, "", null, res, 0)
                || !res.movie || res.fragmented
                || res.video.type.isEmpty() || res.audio.type.isEmpty()) {
                return "";
            }
            if ("isom".equals(res.major) && res.minor == 512
                && brandsEqual(res.brands, "isom", "iso2", "avc1", "mp41")) {
                if (!res.hasEncoder
                    && "VideoHandle".equals(res.video.name)
                    && "SoundHandle".equals(res.audio.name)
                    && "eng".equals(res.video.language)
                    && "eng".equals(res.audio.language)) {
                    return "Android";
                }
                if (res.encoder != null && LAVF_PATTERN.matcher(res.encoder).matches()
                    && "VideoHandler".equals(res.video.name)
                    && "SoundHandler".equals(res.audio.name)
                    && "und".equals(res.video.language)
                    && "und".equals(res.audio.language)) {
                    return "Desktop";
                }
            }
            if (!res.hasEncoder
                && "mp42".equals(res.major) && res.minor == 1
                && brandsEqual(res.brands, "isom", "mp41", "mp42")
                && "Core Media Video".equals(res.video.name)
                && "Core Media Audio".equals(res.audio.name)
                && "und".equals(res.video.language)
                && "und".equals(res.audio.language)) {
                return "iOS";
            }
        } catch (Throwable ignore) {
        }
        return "";
    }
}
