// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.RectF;

import org.telegram.messenger.ChatObject;
import org.telegram.messenger.mogram.AvatarShapes;
import org.telegram.messenger.mogram.MogramSettings;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

import java.util.List;

/**
 * Caches normalized Android Path objects for all 21 avatar shapes and scales them per draw call.
 */
public final class AvatarShapeRenderer {
    private static final Path[] UNIT_PATHS = new Path[AvatarShapes.SHAPE_COUNT];
    private static final ThreadLocal<Path> WORK_PATH = new ThreadLocal<Path>() {
        @Override
        protected Path initialValue() {
            return new Path();
        }
    };
    private static final ThreadLocal<Matrix> WORK_MATRIX = new ThreadLocal<Matrix>() {
        @Override
        protected Matrix initialValue() {
            return new Matrix();
        }
    };

    private AvatarShapeRenderer() {
    }

    public static int peerTypeForObject(TLObject object) {
        if (object instanceof TLRPC.User) {
            return ((TLRPC.User) object).bot ? AvatarShapes.PEER_BOT : AvatarShapes.PEER_USER;
        }
        if (object instanceof TLRPC.Chat) {
            TLRPC.Chat chat = (TLRPC.Chat) object;
            if (chat.forum) {
                return AvatarShapes.PEER_FORUM;
            }
            return ChatObject.isChannelAndNotMegaGroup(chat) ? AvatarShapes.PEER_CHANNEL : AvatarShapes.PEER_GROUP;
        }
        if (object instanceof TLRPC.ChatInvite) {
            TLRPC.ChatInvite inv = (TLRPC.ChatInvite) object;
            if (inv.chat != null) {
                return peerTypeForObject(inv.chat);
            }
            return inv.channel ? AvatarShapes.PEER_CHANNEL : AvatarShapes.PEER_GROUP;
        }
        return AvatarShapes.PEER_NONE;
    }

    // Publish immutable snapshots. A background draw may overlap a preset import.
    private static volatile int[] shapes;
    static {
        MogramSettings.addListener(key -> {
            if (key == null || "*".equals(key) || key.startsWith("look.avatar_shape_")) {
                synchronized (AvatarShapeRenderer.class) {
                    shapes = null;
                }
            }
        });
    }

    private static synchronized int[] loadShapes() {
        if (shapes == null) {
            int[] values = new int[AvatarShapes.PEER_FORUM + 1];
            for (int i = 0; i < values.length; i++) {
                values[i] = AvatarShapes.clampShape(MogramSettings.getInt(AvatarShapes.settingKeyForPeerType(i)));
            }
            shapes = values;
        }
        return shapes;
    }

    public static int shapeForPeerType(int peerType) {
        if (peerType < 0 || peerType > AvatarShapes.PEER_FORUM) return 0;
        int[] values = shapes;
        return (values == null ? loadShapes() : values)[peerType];
    }

    public static Path getPath(int shape, RectF rect) {
        return getPath(shape, rect.left, rect.top, rect.width(), rect.height());
    }

    public static Path getPath(int shape, float left, float top, float width, float height) {
        int clamped = AvatarShapes.clampShape(shape);
        Path unit = getUnitPath(clamped);
        Path out = WORK_PATH.get();
        Matrix m = WORK_MATRIX.get();
        m.reset();
        m.setScale(width, height);
        m.postTranslate(left, top);
        unit.transform(m, out);
        return out;
    }

    private static Path getUnitPath(int shape) {
        Path p = UNIT_PATHS[shape];
        if (p != null) {
            return p;
        }
        synchronized (UNIT_PATHS) {
            p = UNIT_PATHS[shape];
            if (p != null) {
                return p;
            }
            p = compilePath(AvatarShapes.buildUnitShape(shape));
            UNIT_PATHS[shape] = p;
            return p;
        }
    }

    private static Path compilePath(List<AvatarShapes.Segment> segs) {
        Path path = new Path();
        RectF tmp = new RectF();
        for (AvatarShapes.Segment s : segs) {
            float[] c = s.coords;
            switch (s.op) {
                case AvatarShapes.OP_MOVE:
                    path.moveTo(c[0], c[1]);
                    break;
                case AvatarShapes.OP_LINE:
                    path.lineTo(c[0], c[1]);
                    break;
                case AvatarShapes.OP_QUAD:
                    path.quadTo(c[0], c[1], c[2], c[3]);
                    break;
                case AvatarShapes.OP_CUBIC:
                    path.cubicTo(c[0], c[1], c[2], c[3], c[4], c[5]);
                    break;
                case AvatarShapes.OP_ARC:
                    tmp.set(c[0], c[1], c[2], c[3]);
                    path.arcTo(tmp, c[4], c[5]);
                    break;
                case AvatarShapes.OP_OVAL:
                    tmp.set(c[0], c[1], c[2], c[3]);
                    path.addOval(tmp, Path.Direction.CW);
                    break;
                case AvatarShapes.OP_ROUND_RECT:
                    tmp.set(c[0], c[1], c[2], c[3]);
                    path.addRoundRect(tmp, c[4], c[4], Path.Direction.CW);
                    break;
                case AvatarShapes.OP_CLOSE:
                    path.close();
                    break;
            }
        }
        return path;
    }
}
