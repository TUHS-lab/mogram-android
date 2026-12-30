import org.telegram.messenger.mogram.MediaFingerprint;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class MediaFingerprintTest {
    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("FAILED: " + msg);
        }
    }

    private static void putU32Le(byte[] dst, int off, long val) {
        dst[off] = (byte) (val & 0xff);
        dst[off + 1] = (byte) ((val >> 8) & 0xff);
        dst[off + 2] = (byte) ((val >> 16) & 0xff);
        dst[off + 3] = (byte) ((val >> 24) & 0xff);
    }

    private static byte[] oggPage(long serial, long seq, int flags, byte[] payload) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] hdr = new byte[28];
        hdr[0] = 'O'; hdr[1] = 'g'; hdr[2] = 'g'; hdr[3] = 'S';
        hdr[4] = 0;
        hdr[5] = (byte) flags;
        putU32Le(hdr, 14, serial);
        putU32Le(hdr, 18, seq);
        hdr[26] = 1;
        hdr[27] = (byte) payload.length;
        out.write(hdr);
        out.write(payload);
        return out.toByteArray();
    }

    private static byte[] buildOggVoice(int sampleRate, String vendor) throws IOException {
        byte[] opusHead = new byte[19];
        System.arraycopy("OpusHead".getBytes(StandardCharsets.US_ASCII), 0, opusHead, 0, 8);
        opusHead[8] = 1; // version
        opusHead[9] = 1; // channels
        putU32Le(opusHead, 12, sampleRate);

        byte[] vendorBytes = vendor.getBytes(StandardCharsets.UTF_8);
        byte[] opusTags = new byte[8 + 4 + vendorBytes.length + 4];
        System.arraycopy("OpusTags".getBytes(StandardCharsets.US_ASCII), 0, opusTags, 0, 8);
        putU32Le(opusTags, 8, vendorBytes.length);
        System.arraycopy(vendorBytes, 0, opusTags, 12, vendorBytes.length);
        putU32Le(opusTags, 12 + vendorBytes.length, 0);

        ByteArrayOutputStream ogg = new ByteArrayOutputStream();
        ogg.write(oggPage(1234L, 0, 2, opusHead));
        ogg.write(oggPage(1234L, 1, 0, opusTags));
        return ogg.toByteArray();
    }

    private static byte[] mp4Box(String type, byte[] body) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int size = 8 + body.length;
        out.write((size >> 24) & 0xff);
        out.write((size >> 16) & 0xff);
        out.write((size >> 8) & 0xff);
        out.write(size & 0xff);
        out.write(type.getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        return out.toByteArray();
    }

    private static byte[] buildMp4RoundVideo(String major, int minor, String[] brands,
            String vName, String vLang, String aName, String aLang, String encoder) throws IOException {
        ByteArrayOutputStream ftyp = new ByteArrayOutputStream();
        ftyp.write(major.getBytes(StandardCharsets.ISO_8859_1));
        ftyp.write((minor >> 24) & 0xff); ftyp.write((minor >> 16) & 0xff);
        ftyp.write((minor >> 8) & 0xff); ftyp.write(minor & 0xff);
        for (String b : brands) {
            ftyp.write(b.getBytes(StandardCharsets.ISO_8859_1));
        }

        byte[] vTrak = mp4Box("trak", mp4Box("mdia", concat(
            hdlrBox("vide", vName),
            mdhdBox(vLang)
        )));
        byte[] aTrak = mp4Box("trak", mp4Box("mdia", concat(
            hdlrBox("soun", aName),
            mdhdBox(aLang)
        )));

        ByteArrayOutputStream moovBody = new ByteArrayOutputStream();
        moovBody.write(vTrak);
        moovBody.write(aTrak);
        if (encoder != null) {
            byte[] encBytes = encoder.getBytes(StandardCharsets.UTF_8);
            byte[] dataBody = new byte[8 + encBytes.length];
            dataBody[3] = 1; // UTF-8
            System.arraycopy(encBytes, 0, dataBody, 8, encBytes.length);
            byte[] tooBox = mp4Box("\u00a9too", mp4Box("data", dataBody));
            byte[] ilstBox = mp4Box("ilst", tooBox);
            byte[] metaBody = concat(new byte[4], ilstBox);
            moovBody.write(mp4Box("udta", mp4Box("meta", metaBody)));
        }
        return concat(mp4Box("ftyp", ftyp.toByteArray()), mp4Box("moov", moovBody.toByteArray()));
    }

    private static byte[] hdlrBox(String type, String name) throws IOException {
        byte[] nb = name.getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[24 + nb.length + 1];
        System.arraycopy(type.getBytes(StandardCharsets.ISO_8859_1), 0, body, 8, 4);
        System.arraycopy(nb, 0, body, 24, nb.length);
        return mp4Box("hdlr", body);
    }

    private static byte[] mdhdBox(String lang) throws IOException {
        byte[] body = new byte[24];
        int packed = ((lang.charAt(0) - 96) << 10) | ((lang.charAt(1) - 96) << 5) | (lang.charAt(2) - 96);
        body[20] = (byte) ((packed >> 8) & 0xff);
        body[21] = (byte) (packed & 0xff);
        return mp4Box("mdhd", body);
    }

    private static byte[] concat(byte[] a, byte[] b) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(a);
        out.write(b);
        return out.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        check("Telegram X".equals(MediaFingerprint.voicePlatform(buildOggVoice(48000, "libopus unknown"))), "Telegram X voice");
        check("macOS".equals(MediaFingerprint.voicePlatform(buildOggVoice(48000, "libopus 1.3.1-fixed"))), "macOS voice");
        check("Web A".equals(MediaFingerprint.voicePlatform(buildOggVoice(48000, "telegram-web-a"))), "Web A voice");
        check("Web K".equals(MediaFingerprint.voicePlatform(buildOggVoice(48000, "tweb"))), "Web K voice");
        check("iOS".equals(MediaFingerprint.voicePlatform(buildOggVoice(48000, "libopus 1.5.1"))), "iOS voice");
        check("Android".equals(MediaFingerprint.voicePlatform(buildOggVoice(48000, "libopus unknown-fixed"))), "Android voice");
        check("Desktop".equals(MediaFingerprint.voicePlatform(buildOggVoice(48000, "Lavf60.16.100"))), "Desktop voice");

        MediaFingerprint.OggVoiceInfo info = MediaFingerprint.inspectVoiceOgg(buildOggVoice(24000, "Lavf61.1.100"));
        check(info.sampleRate == 24000, "sample rate 24000");
        check("Lavf61.1.100".equals(info.vendor), "vendor preserved");
        check("Desktop".equals(info.platform), "Desktop platform");

        check("".equals(MediaFingerprint.voicePlatform(new byte[] {1, 2, 3})), "corrupt voice safe");

        byte[] androidMp4 = buildMp4RoundVideo("isom", 512, new String[] {"isom", "iso2", "avc1", "mp41"},
            "VideoHandle", "eng", "SoundHandle", "eng", null);
        check("Android".equals(MediaFingerprint.roundVideoPlatform(new MediaFingerprint.ByteArraySource(androidMp4))), "Android round video");

        byte[] desktopMp4 = buildMp4RoundVideo("isom", 512, new String[] {"isom", "iso2", "avc1", "mp41"},
            "VideoHandler", "und", "SoundHandler", "und", "Lavf60.3.100");
        check("Desktop".equals(MediaFingerprint.roundVideoPlatform(new MediaFingerprint.ByteArraySource(desktopMp4))), "Desktop round video");

        byte[] iosMp4 = buildMp4RoundVideo("mp42", 1, new String[] {"isom", "mp41", "mp42"},
            "Core Media Video", "und", "Core Media Audio", "und", null);
        check("iOS".equals(MediaFingerprint.roundVideoPlatform(new MediaFingerprint.ByteArraySource(iosMp4))), "iOS round video");

        check("".equals(MediaFingerprint.roundVideoPlatform(new MediaFingerprint.ByteArraySource(new byte[4]))), "corrupt mp4 safe");

        System.out.println("MediaFingerprintTest PASSED");
    }
}
