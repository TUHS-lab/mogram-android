import org.telegram.messenger.mogram.FancyFontTransform;

public final class FancyFontTransformTest {
    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new AssertionError("Assertion failed: " + msg);
        }
    }

    public static void main(String[] args) {
        check(FancyFontTransform.CHOICE_RES.length == 15, "15 font choices");
        check(FancyFontTransform.shouldSkipMessage(".calc 2+2"), "dot command skipped");
        check(FancyFontTransform.shouldSkipMessage("/start"), "slash command skipped");
        check(FancyFontTransform.shouldSkipMessage("   "), "blank skipped");
        check(!FancyFontTransform.shouldSkipMessage("hello world"), "normal message allowed");

        String bold = FancyFontTransform.transformText("Hello @user example.com #tag", FancyFontTransform.MODE_UNI_BOLD);
        check(!bold.startsWith("Hello"), "latin Hello transformed");
        check(bold.contains("@user"), "mention preserved");
        check(bold.contains("example.com"), "domain preserved");
        check(bold.contains("#tag"), "hashtag preserved");

        String ru = FancyFontTransform.transformText("Привет test", FancyFontTransform.MODE_UNI_WIDE);
        check(ru.startsWith("Привет "), "cyrillic untouched");
        check(ru.endsWith("\uff54\uff45\uff53\uff54"), "wide ascii transformed");

        String small = FancyFontTransform.transformText("abz 123", FancyFontTransform.MODE_UNI_SMALL_CAPS);
        check(small.endsWith(" 123"), "digits untouched in small caps");
        check(!small.startsWith("abz"), "small caps transformed");
        System.out.println("FancyFontTransformTest passed.");
    }
}
