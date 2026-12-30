// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/**
 * Pure-Java JPEG/PNG metadata stripper matching Desktop Mogram::Tweaks::StripMetadata.
 * Strips EXIF/XMP/IPTC/COM/text/time metadata while preserving JPEG orientation (> 1)
 * and ICC/codec segments so image rendering does not break.
 */
public final class MetadataStripperLogic {
    private MetadataStripperLogic() {
    }

    private static final int MARKER_SOI = 0xD8;
    private static final int MARKER_SOS = 0xDA;
    private static final int MARKER_APP1 = 0xE1;
    private static final int MARKER_APP13 = 0xED;
    private static final int MARKER_COM = 0xFE;

    private static final byte[] PNG_SIG = new byte[]{
        (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    public static int exifOrientation(byte[] segment) {
        if (segment == null || segment.length < 14) {
            return 0;
        }
        if (segment[0] != 'E' || segment[1] != 'x' || segment[2] != 'i'
                || segment[3] != 'f' || segment[4] != 0 || segment[5] != 0) {
            return 0;
        }
        int off = 6;
        int len = segment.length - 6;
        boolean little = segment[off] == 'I' && segment[off + 1] == 'I';
        if (!little && !(segment[off] == 'M' && segment[off + 1] == 'M')) {
            return 0;
        }
        int first = read32(segment, off + 4, len, little);
        if (first < 8) {
            return 0;
        }
        int count = read16(segment, off + first, off + len - (off + first), little);
        if (count <= 0 || count > 256) {
            return 0;
        }
        for (int i = 0; i < count; i++) {
            int entry = first + 2 + i * 12;
            int tag = read16(segment, off + entry, segment.length - (off + entry), little);
            if (tag == 0x0112) {
                int value = read16(segment, off + entry + 8, segment.length - (off + entry + 8), little);
                return (value >= 1 && value <= 8) ? value : 0;
            }
        }
        return 0;
    }

    private static int read16(byte[] data, int at, int avail, boolean little) {
        if (at < 0 || avail < 2 || at + 2 > data.length) {
            return -1;
        }
        int b0 = data[at] & 0xFF;
        int b1 = data[at + 1] & 0xFF;
        return little ? (b0 | (b1 << 8)) : ((b0 << 8) | b1);
    }

    private static int read32(byte[] data, int at, int avail, boolean little) {
        if (at < 0 || avail < 4 || at + 4 > data.length) {
            return -1;
        }
        int b0 = data[at] & 0xFF;
        int b1 = data[at + 1] & 0xFF;
        int b2 = data[at + 2] & 0xFF;
        int b3 = data[at + 3] & 0xFF;
        if (little) {
            return b0 | (b1 << 8) | (b2 << 16) | (b3 << 24);
        }
        return (b0 << 24) | (b1 << 16) | (b2 << 8) | b3;
    }

    private static byte[] orientationOnlySegment(int orientation) {
        byte[] tiff = new byte[]{
            'M', 'M', 0, 0x2A,
            0, 0, 0, 8,
            0, 1,
            0x01, 0x12,
            0, 3,
            0, 0, 0, 1,
            0, (byte) orientation, 0, 0,
            0, 0, 0, 0
        };
        int length = 2 + 6 + tiff.length;
        byte[] seg = new byte[2 + length];
        seg[0] = (byte) 0xFF;
        seg[1] = (byte) MARKER_APP1;
        seg[2] = (byte) ((length >> 8) & 0xFF);
        seg[3] = (byte) (length & 0xFF);
        seg[4] = 'E';
        seg[5] = 'x';
        seg[6] = 'i';
        seg[7] = 'f';
        seg[8] = 0;
        seg[9] = 0;
        System.arraycopy(tiff, 0, seg, 10, tiff.length);
        return seg;
    }

    public static byte[] stripJpeg(byte[] bytes) {
        if (bytes == null || bytes.length < 4 || (bytes[0] & 0xFF) != 0xFF || (bytes[1] & 0xFF) != MARKER_SOI) {
            return bytes;
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream(bytes.length);
        int orientation = 0;
        int at = 2;
        while (at + 4 <= bytes.length) {
            if ((bytes[at] & 0xFF) != 0xFF) {
                return bytes;
            }
            int marker = bytes[at + 1] & 0xFF;
            if (marker == 0xFF) {
                at++;
                continue;
            }
            if (marker == MARKER_SOS) {
                break;
            }
            if (marker == 0x00 || (marker >= 0xD0 && marker <= 0xD9)) {
                body.write(bytes, at, 2);
                at += 2;
                continue;
            }
            int length = ((bytes[at + 2] & 0xFF) << 8) | (bytes[at + 3] & 0xFF);
            if (length < 2 || at + 2 + length > bytes.length) {
                return bytes;
            }
            if (marker == MARKER_APP1) {
                byte[] segment = Arrays.copyOfRange(bytes, at + 4, at + 2 + length);
                int found = exifOrientation(segment);
                if (found > 0) {
                    orientation = found;
                }
            } else if (marker != MARKER_APP13 && marker != MARKER_COM) {
                body.write(bytes, at, 2 + length);
            }
            at += 2 + length;
        }
        body.write(bytes, at, bytes.length - at);

        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length);
        out.write(bytes, 0, 2);
        if (orientation > 1) {
            byte[] orient = orientationOnlySegment(orientation);
            out.write(orient, 0, orient.length);
        }
        byte[] rest = body.toByteArray();
        out.write(rest, 0, rest.length);
        return out.toByteArray();
    }

    public static byte[] stripPng(byte[] bytes) {
        if (bytes == null || bytes.length < PNG_SIG.length) {
            return bytes;
        }
        for (int i = 0; i < PNG_SIG.length; i++) {
            if (bytes[i] != PNG_SIG[i]) {
                return bytes;
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length);
        out.write(PNG_SIG, 0, PNG_SIG.length);
        int at = PNG_SIG.length;
        while (at + 12 <= bytes.length) {
            int length = ((bytes[at] & 0xFF) << 24)
                    | ((bytes[at + 1] & 0xFF) << 16)
                    | ((bytes[at + 2] & 0xFF) << 8)
                    | (bytes[at + 3] & 0xFF);
            if (length < 0 || at + 12 + length > bytes.length) {
                return bytes;
            }
            String type = new String(new char[]{
                (char) (bytes[at + 4] & 0xFF),
                (char) (bytes[at + 5] & 0xFF),
                (char) (bytes[at + 6] & 0xFF),
                (char) (bytes[at + 7] & 0xFF)
            });
            boolean drop = "eXIf".equals(type)
                    || "tEXt".equals(type)
                    || "zTXt".equals(type)
                    || "iTXt".equals(type)
                    || "tIME".equals(type);
            if (!drop) {
                out.write(bytes, at, 12 + length);
            }
            at += 12 + length;
        }
        if (at != bytes.length) {
            return bytes;
        }
        return out.toByteArray();
    }

    public static byte[] stripMetadata(byte[] bytes) {
        if (bytes == null || bytes.length < 8) {
            return bytes;
        }
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == MARKER_SOI) {
            return stripJpeg(bytes);
        }
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') {
            return stripPng(bytes);
        }
        return bytes;
    }
}
