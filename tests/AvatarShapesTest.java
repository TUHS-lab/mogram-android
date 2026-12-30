import org.telegram.messenger.mogram.AvatarShapes;

import java.util.List;

public final class AvatarShapesTest {
    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new AssertionError("Assertion failed: " + msg);
        }
    }

    public static void main(String[] args) {
        check(AvatarShapes.CHOICE_RES.length == AvatarShapes.SHAPE_COUNT, "21 choices defined");
        for (int s = 0; s < AvatarShapes.SHAPE_COUNT; s++) {
            List<AvatarShapes.Segment> segs = AvatarShapes.buildUnitShape(s);
            check(!segs.isEmpty(), "shape " + s + " non-empty");
            for (AvatarShapes.Segment seg : segs) {
                for (int i = 0; i < seg.coords.length; i++) {
                    float v = seg.coords[i];
                    if (seg.op == AvatarShapes.OP_ARC && i >= 4) {
                        continue;
                    }
                    check(v >= -0.05f && v <= 1.05f, "coord within unit bounds for shape " + s + ": " + v);
                }
            }
        }
        check(AvatarShapes.clampShape(-1) == 0, "clamp negative");
        check(AvatarShapes.clampShape(999) == 0, "clamp overflow");
        check("look.avatar_shape_users".equals(AvatarShapes.settingKeyForPeerType(AvatarShapes.PEER_USER)), "user key");
        check("look.avatar_shape_bots".equals(AvatarShapes.settingKeyForPeerType(AvatarShapes.PEER_BOT)), "bot key");
        check("look.avatar_shape_groups".equals(AvatarShapes.settingKeyForPeerType(AvatarShapes.PEER_GROUP)), "group key");
        check("look.avatar_shape_channels".equals(AvatarShapes.settingKeyForPeerType(AvatarShapes.PEER_CHANNEL)), "channel key");
        check("look.avatar_shape_forums".equals(AvatarShapes.settingKeyForPeerType(AvatarShapes.PEER_FORUM)), "forum key");
        System.out.println("AvatarShapesTest passed.");
    }
}
