import org.telegram.messenger.mogram.SongSpectrum;

public class SongSpectrumTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        final int rate = 48000;
        float[] bands = new float[SongSpectrum.BANDS];
        float[] bass = new float[1024], treble = new float[1024];
        for (int i = 0; i < bass.length; i++) {
            bass[i] = (float) (.2 * Math.sin(2 * Math.PI * 48 * i / rate));
            treble[i] = (float) (.2 * Math.sin(2 * Math.PI * 8000 * i / rate));
        }

        SongSpectrum.Timeline timeline = new SongSpectrum.Timeline();
        SongSpectrum.listen(true);
        check(SongSpectrum.wanted(), "subscriber activates capture");
        timeline.publish(bass, rate, 1_000_000);
        timeline.publish(treble, rate, 1_020_000);
        timeline.setCursor(950_000);
        check(!timeline.sample(bands), "decoded data is not shown before it is heard");
        timeline.setCursor(1_000_000);
        check(timeline.sample(bands) && bands[0] > .8f && bands[8] < .15f, "bass at its presentation time");
        timeline.setCursor(1_020_000);
        check(timeline.sample(bands) && bands[8] > .8f, "treble transient at its presentation time");
        timeline.setCursor(1_200_000);
        check(!timeline.sample(bands), "old data expires during a stall");
        timeline.clear();
        timeline.setCursor(1_000_000);
        check(!timeline.sample(bands), "seek clears decoder history");
        SongSpectrum.listen(false);
        check(!SongSpectrum.wanted(), "no capture without subscribers");
        System.out.println("SongSpectrumTest passed");
    }
}
