// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java parametric geometry for all 21 Mogram Desktop avatar shapes.
 * Coordinates live in unit square [0, 1] x [0, 1].
 */
public final class AvatarShapes {
    public static final int PEER_NONE = -1;
    public static final int PEER_USER = 0;
    public static final int PEER_BOT = 1;
    public static final int PEER_GROUP = 2;
    public static final int PEER_CHANNEL = 3;
    public static final int PEER_FORUM = 4;

    public static final int SHAPE_COUNT = 21;

    public static final int OP_MOVE = 0;
    public static final int OP_LINE = 1;
    public static final int OP_QUAD = 2;
    public static final int OP_CUBIC = 3;
    public static final int OP_ARC = 4;
    public static final int OP_OVAL = 5;
    public static final int OP_ROUND_RECT = 6;
    public static final int OP_CLOSE = 7;

    public static final class Segment {
        public final int op;
        public final float[] coords;

        public Segment(int op, float... coords) {
            this.op = op;
            this.coords = coords;
        }
    }

    public static final String[] CHOICE_RES = {
        "MogShapeDefault",
        "MogShapeCircle",
        "MogShapeRoundSquare",
        "MogShapeSuperellipse",
        "MogShapeSquare",
        "MogShapeHexagon",
        "MogShapeOctagon",
        "MogShapeDiamond",
        "MogShapeShield",
        "MogShapeHeart",
        "MogShapeStar",
        "MogShapeWavy",
        "MogShapeFlower",
        "MogShapeDrop",
        "MogShapeTriangle",
        "MogShapePentagon",
        "MogShapeOvalV",
        "MogShapeOvalH",
        "MogShapeLeaf",
        "MogShapeChamfer",
        "MogShapePetal"
    };

    private AvatarShapes() {
    }

    public static int clampShape(int shape) {
        if (shape < 0 || shape >= SHAPE_COUNT) {
            return 0;
        }
        return shape;
    }

    public static String settingKeyForPeerType(int peerType) {
        switch (peerType) {
            case PEER_BOT:
                return "look.avatar_shape_bots";
            case PEER_GROUP:
                return "look.avatar_shape_groups";
            case PEER_CHANNEL:
                return "look.avatar_shape_channels";
            case PEER_FORUM:
                return "look.avatar_shape_forums";
            case PEER_USER:
            default:
                return "look.avatar_shape_users";
        }
    }

    public static List<Segment> buildUnitShape(int shape) {
        List<Segment> out = new ArrayList<>();
        switch (clampShape(shape)) {
            case 0:
            case 1:
                out.add(new Segment(OP_OVAL, 0f, 0f, 1f, 1f));
                break;
            case 2:
                out.add(new Segment(OP_ROUND_RECT, 0f, 0f, 1f, 1f, 0.30f));
                break;
            case 3:
                buildPolar(out, a -> {
                    double c = Math.abs(Math.cos(a));
                    double s = Math.abs(Math.sin(a));
                    return 0.5 / Math.pow(Math.pow(c, 4) + Math.pow(s, 4), 0.25);
                });
                break;
            case 4:
                out.add(new Segment(OP_ROUND_RECT, 0f, 0f, 1f, 1f, 0.10f));
                break;
            case 5:
                buildRoundedPoly(out, regularPolygon(6, 0.5, -Math.PI / 2.0), 0.14);
                break;
            case 6:
                buildRoundedPoly(out, regularPolygon(8, 0.5, -Math.PI / 8.0), 0.10);
                break;
            case 7:
                buildRoundedPoly(out, new float[][]{{0.5f, 0f}, {1f, 0.5f}, {0.5f, 1f}, {0f, 0.5f}}, 0.16);
                break;
            case 8:
                buildRoundedPoly(out, new float[][]{{0.08f, 0.04f}, {0.92f, 0.04f}, {0.92f, 0.55f}, {0.5f, 0.98f}, {0.08f, 0.55f}}, 0.14);
                break;
            case 9:
                out.add(new Segment(OP_MOVE, 0.5f, 0.95f));
                out.add(new Segment(OP_CUBIC, 0.15f, 0.70f, 0.02f, 0.50f, 0.02f, 0.30f));
                out.add(new Segment(OP_CUBIC, 0.02f, 0.12f, 0.17f, 0.03f, 0.30f, 0.03f));
                out.add(new Segment(OP_CUBIC, 0.40f, 0.03f, 0.47f, 0.09f, 0.50f, 0.16f));
                out.add(new Segment(OP_CUBIC, 0.53f, 0.09f, 0.60f, 0.03f, 0.70f, 0.03f));
                out.add(new Segment(OP_CUBIC, 0.83f, 0.03f, 0.98f, 0.12f, 0.98f, 0.30f));
                out.add(new Segment(OP_CUBIC, 0.98f, 0.50f, 0.85f, 0.70f, 0.50f, 0.95f));
                out.add(new Segment(OP_CLOSE));
                break;
            case 10: {
                float[][] pts = new float[10][2];
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2.0 + i * Math.PI / 5.0;
                    double r = (i % 2 != 0) ? 0.23 : 0.50;
                    pts[i][0] = (float) (0.5 + r * Math.cos(a));
                    pts[i][1] = (float) (0.53 + r * Math.sin(a));
                }
                buildRoundedPoly(out, pts, 0.07);
                break;
            }
            case 11:
                buildPolar(out, a -> 0.43 + 0.07 * Math.cos(10.0 * a));
                break;
            case 12:
                buildPolar(out, a -> 0.37 + 0.13 * Math.cos(6.0 * a));
                break;
            case 13:
                out.add(new Segment(OP_MOVE, 0.5f, 0.02f));
                out.add(new Segment(OP_CUBIC, 0.65f, 0.25f, 0.92f, 0.38f, 0.92f, 0.62f));
                out.add(new Segment(OP_CUBIC, 0.92f, 0.84f, 0.74f, 0.98f, 0.50f, 0.98f));
                out.add(new Segment(OP_CUBIC, 0.26f, 0.98f, 0.08f, 0.84f, 0.08f, 0.62f));
                out.add(new Segment(OP_CUBIC, 0.08f, 0.38f, 0.35f, 0.25f, 0.50f, 0.02f));
                out.add(new Segment(OP_CLOSE));
                break;
            case 14:
                buildRoundedPoly(out, new float[][]{{0.5f, 0.06f}, {0.97f, 0.90f}, {0.03f, 0.90f}}, 0.20);
                break;
            case 15:
                buildRoundedPoly(out, regularPolygon(5, 0.52, -Math.PI / 2.0), 0.14);
                break;
            case 16:
                out.add(new Segment(OP_OVAL, 0.14f, 0f, 0.86f, 1f));
                break;
            case 17:
                out.add(new Segment(OP_OVAL, 0f, 0.14f, 1f, 0.86f));
                break;
            case 18: {
                float big = 0.5f;
                float small = 0.08f;
                out.add(new Segment(OP_MOVE, big, 0f));
                out.add(new Segment(OP_LINE, 1f - small, 0f));
                out.add(new Segment(OP_ARC, 1f - 2f * small, 0f, 1f, 2f * small, -90f, 90f));
                out.add(new Segment(OP_LINE, 1f, 1f - big));
                out.add(new Segment(OP_ARC, 1f - 2f * big, 1f - 2f * big, 1f, 1f, 0f, 90f));
                out.add(new Segment(OP_LINE, small, 1f));
                out.add(new Segment(OP_ARC, 0f, 1f - 2f * small, 2f * small, 1f, 90f, 90f));
                out.add(new Segment(OP_LINE, 0f, big));
                out.add(new Segment(OP_ARC, 0f, 0f, 2f * big, 2f * big, 180f, 90f));
                out.add(new Segment(OP_CLOSE));
                break;
            }
            case 19:
                buildRoundedPoly(out, new float[][]{
                    {0.28f, 0f}, {0.72f, 0f}, {1f, 0.28f}, {1f, 0.72f},
                    {0.72f, 1f}, {0.28f, 1f}, {0f, 0.72f}, {0f, 0.28f}
                }, 0.03);
                break;
            case 20: {
                float big = 0.5f;
                out.add(new Segment(OP_MOVE, big, 0f));
                out.add(new Segment(OP_ARC, 1f - 2f * big, 0f, 1f, 2f * big, -90f, 90f));
                out.add(new Segment(OP_LINE, 1f, 1f));
                out.add(new Segment(OP_LINE, big, 1f));
                out.add(new Segment(OP_ARC, 0f, 1f - 2f * big, 2f * big, 1f, 90f, 90f));
                out.add(new Segment(OP_LINE, 0f, big));
                out.add(new Segment(OP_ARC, 0f, 0f, 2f * big, 2f * big, 180f, 90f));
                out.add(new Segment(OP_CLOSE));
                break;
            }
        }
        return Collections.unmodifiableList(out);
    }

    private interface PolarFn {
        double radius(double angleRad);
    }

    private static void buildPolar(List<Segment> out, PolarFn fn) {
        final int steps = 180;
        for (int i = 0; i < steps; i++) {
            double a = i * 2.0 * Math.PI / steps;
            double r = fn.radius(a);
            float x = (float) (0.5 + r * Math.cos(a));
            float y = (float) (0.5 + r * Math.sin(a));
            out.add(new Segment(i == 0 ? OP_MOVE : OP_LINE, x, y));
        }
        out.add(new Segment(OP_CLOSE));
    }

    private static float[][] regularPolygon(int sides, double radius, double startAngle) {
        float[][] pts = new float[sides][2];
        for (int i = 0; i < sides; i++) {
            double a = startAngle + i * 2.0 * Math.PI / sides;
            pts[i][0] = (float) (0.5 + radius * Math.cos(a));
            pts[i][1] = (float) (0.5 + radius * Math.sin(a));
        }
        return pts;
    }

    private static void buildRoundedPoly(List<Segment> out, float[][] pts, double radius) {
        int count = pts.length;
        for (int i = 0; i < count; i++) {
            float[] prev = pts[(i + count - 1) % count];
            float[] cur = pts[i];
            float[] next = pts[(i + 1) % count];
            double dxPrev = prev[0] - cur[0];
            double dyPrev = prev[1] - cur[1];
            double dxNext = next[0] - cur[0];
            double dyNext = next[1] - cur[1];
            double lenPrev = Math.hypot(dxPrev, dyPrev);
            double lenNext = Math.hypot(dxNext, dyNext);
            double r = Math.min(radius, Math.min(lenPrev / 2.0, lenNext / 2.0));
            float sx = (float) (cur[0] + dxPrev * (r / lenPrev));
            float sy = (float) (cur[1] + dyPrev * (r / lenPrev));
            float ex = (float) (cur[0] + dxNext * (r / lenNext));
            float ey = (float) (cur[1] + dyNext * (r / lenNext));
            out.add(new Segment(i == 0 ? OP_MOVE : OP_LINE, sx, sy));
            out.add(new Segment(OP_QUAD, cur[0], cur[1], ex, ey));
        }
        out.add(new Segment(OP_CLOSE));
    }
}

