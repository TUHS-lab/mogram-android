// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
import org.telegram.messenger.mogram.MetadataStripperLogic;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

public final class MetadataStripperTest {
    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("Assertion failed: " + msg);
        }
    }

    private static byte[] pngChunk(String type, byte[] data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int len = data.length;
        out.write((len >> 24) & 0xFF);
        out.write((len >> 16) & 0xFF);
        out.write((len >> 8) & 0xFF);
        out.write(len & 0xFF);
        byte[] t = type.getBytes(StandardCharsets.US_ASCII);
        out.write(t, 0, 4);
        out.write(data, 0, len);
        out.write(0);
        out.write(0);
        out.write(0);
        out.write(0);
        return out.toByteArray();
    }

    private static boolean containsAscii(byte[] haystack, String needle) {
        String s = new String(haystack, StandardCharsets.ISO_8859_1);
        return s.contains(needle);
    }

    public static void main(String[] args) throws Exception {
        // Test JPEG stripping: keeps SOF/SOS, drops COM & GPS EXIF, preserves Orientation=6
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        jpeg.write(new byte[]{(byte) 0xFF, (byte) 0xD8}); // SOI
        // APP1 with Little-Endian TIFF having Orientation (0x0112)=6 and Model tag (0x0110)
        byte[] app1Payload = new byte[]{
            'E', 'x', 'i', 'f', 0, 0,
            'I', 'I', 0x2A, 0, 8, 0, 0, 0,
            2, 0, // count = 2
            0x10, 0x01, 2, 0, 5, 0, 0, 0, 'T', 'E', 'S', 'T',
            0x12, 0x01, 3, 0, 1, 0, 0, 0, 6, 0, 0, 0
        };
        int app1Len = 2 + app1Payload.length;
        jpeg.write(new byte[]{(byte) 0xFF, (byte) 0xE1, (byte) (app1Len >> 8), (byte) (app1Len & 0xFF)});
        jpeg.write(app1Payload);
        // COM comment with GPS secret
        byte[] com = "SecretCamera".getBytes(StandardCharsets.US_ASCII);
        int comLen = 2 + com.length;
        jpeg.write(new byte[]{(byte) 0xFF, (byte) 0xFE, (byte) (comLen >> 8), (byte) (comLen & 0xFF)});
        jpeg.write(com);
        // SOS + dummy image data
        jpeg.write(new byte[]{(byte) 0xFF, (byte) 0xDA, 0, 4, 1, 2, 3, 4});

        byte[] strippedJpeg = MetadataStripperLogic.stripMetadata(jpeg.toByteArray());
        check(!containsAscii(strippedJpeg, "SecretCamera"), "COM stripped");
        check(!containsAscii(strippedJpeg, "TEST"), "EXIF non-orientation stripped");
        check(strippedJpeg.length > 10, "JPEG intact");
        // Verify Orientation=6 was preserved in new APP1 segment
        byte[] seg = new byte[strippedJpeg.length - 6];
        System.arraycopy(strippedJpeg, 6, seg, 0, 32);
        check(MetadataStripperLogic.exifOrientation(seg) == 6, "Orientation 6 preserved");

        // Test PNG stripping
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        png.write(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A});
        png.write(pngChunk("IHDR", new byte[]{1, 2, 3, 4}));
        png.write(pngChunk("tEXt", "AuthorSecret".getBytes(StandardCharsets.US_ASCII)));
        png.write(pngChunk("eXIf", "GPSDATA".getBytes(StandardCharsets.US_ASCII)));
        png.write(pngChunk("IDAT", new byte[]{9, 9}));
        png.write(pngChunk("IEND", new byte[0]));
        byte[] strippedPng = MetadataStripperLogic.stripMetadata(png.toByteArray());
        check(containsAscii(strippedPng, "IHDR"), "IHDR kept");
        check(containsAscii(strippedPng, "IDAT"), "IDAT kept");
        check(!containsAscii(strippedPng, "AuthorSecret"), "tEXt dropped");
        check(!containsAscii(strippedPng, "GPSDATA"), "eXIf dropped");

        System.out.println("MetadataStripperTest OK");
    }
}
