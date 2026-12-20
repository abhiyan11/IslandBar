package com.islandbar;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Vector glyphs shared by the panel (drawn with Paths so they stay crisp at any size). */
final class Icons {
    static final int PLAY = 0, PAUSE = 1, PREV = 2, NEXT = 3, WIFI = 4, BT = 5, TORCH = 6, MOON = 7,
            TIMER = 8, SHOT = 9, LOCK = 10, GEAR = 11, SPEAKER = 12, PANEL = 13,
            NOTE = 14, PHONE = 15, BOLT = 16, MIC = 17, BELL = 18, HEADPHONES = 19, STOPWATCH = 20;

    private static final Path P = new Path(), CUT = new Path();
    private static final RectF R = new RectF();

    static void draw(Canvas c, Paint p, int type, float x, float y, float s, int col, float dp) {
        p.setShader(null);
        p.setColor(col);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStyle(Paint.Style.FILL);
        switch (type) {
            case PLAY:
                P.reset(); P.moveTo(x - s * 0.7f, y - s); P.lineTo(x + s, y); P.lineTo(x - s * 0.7f, y + s); P.close();
                c.drawPath(P, p); break;
            case PAUSE: {
                float bw = s * 0.42f;
                c.drawRoundRect(x - s * 0.75f, y - s, x - s * 0.75f + bw, y + s, bw / 3, bw / 3, p);
                c.drawRoundRect(x + s * 0.75f - bw, y - s, x + s * 0.75f, y + s, bw / 3, bw / 3, p);
                break;
            }
            case PREV: case NEXT: {
                int d = type == NEXT ? 1 : -1;
                for (int k = 0; k < 2; k++) {
                    float ox = x + d * (k == 0 ? -s * 0.55f : s * 0.45f);
                    P.reset(); P.moveTo(ox - d * s * 0.5f, y - s * 0.75f); P.lineTo(ox + d * s * 0.5f, y); P.lineTo(ox - d * s * 0.5f, y + s * 0.75f); P.close();
                    c.drawPath(P, p);
                }
                break;
            }
            case WIFI: {
                float by = y + s * 0.6f, r = s * 1.25f;
                R.set(x - r, by - r, x + r, by + r);
                c.drawArc(R, 225, 90, true, p);
                break;
            }
            case BT:
                stroke(p, 1.6f * dp);
                P.reset(); P.moveTo(x - 0.55f * s, y - 0.45f * s); P.lineTo(x + 0.5f * s, y + 0.48f * s); P.lineTo(x, y + 0.95f * s);
                P.lineTo(x, y - 0.95f * s); P.lineTo(x + 0.5f * s, y - 0.48f * s); P.lineTo(x - 0.55f * s, y + 0.45f * s);
                c.drawPath(P, p); break;
            case TORCH:
                P.reset(); P.moveTo(x - s * 0.6f, y - s); P.lineTo(x + s * 0.6f, y - s); P.lineTo(x + s * 0.32f, y - s * 0.3f); P.lineTo(x - s * 0.32f, y - s * 0.3f); P.close();
                c.drawPath(P, p);
                c.drawRoundRect(x - s * 0.3f, y - s * 0.22f, x + s * 0.3f, y + s, s * 0.12f, s * 0.12f, p);
                break;
            case MOON:
                P.reset(); P.addCircle(x, y, s * 0.85f, Path.Direction.CW);
                CUT.reset(); CUT.addCircle(x + s * 0.45f, y - s * 0.35f, s * 0.7f, Path.Direction.CW);
                P.op(CUT, Path.Op.DIFFERENCE);
                c.drawPath(P, p); break;
            case TIMER:
                stroke(p, 1.6f * dp);
                c.drawCircle(x, y + s * 0.12f, s * 0.82f, p);
                c.drawLine(x, y + s * 0.12f, x, y - s * 0.36f, p);
                c.drawLine(x - s * 0.3f, y - s, x + s * 0.3f, y - s, p);
                break;
            case SHOT: {
                stroke(p, 1.6f * dp);
                float k = s * 0.45f;
                for (int qx = -1; qx <= 1; qx += 2) for (int qy = -1; qy <= 1; qy += 2) {
                    float cx = x + qx * s, cy = y + qy * s;
                    c.drawLine(cx, cy, cx - qx * k, cy, p);
                    c.drawLine(cx, cy, cx, cy - qy * k, p);
                }
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(x, y, s * 0.28f, p);
                break;
            }
            case LOCK:
                c.drawRoundRect(x - s * 0.7f, y - s * 0.1f, x + s * 0.7f, y + s, s * 0.2f, s * 0.2f, p);
                stroke(p, 1.6f * dp);
                R.set(x - s * 0.45f, y - s, x + s * 0.45f, y + s * 0.1f);
                c.drawArc(R, 180, 180, false, p);
                c.drawLine(x - s * 0.45f, y - s * 0.45f, x - s * 0.45f, y - s * 0.1f, p);
                c.drawLine(x + s * 0.45f, y - s * 0.45f, x + s * 0.45f, y - s * 0.1f, p);
                break;
            case GEAR:
                stroke(p, 2.2f * dp);
                for (int i = 0; i < 6; i++) {
                    double an = i * Math.PI / 3;
                    c.drawLine(x + (float) Math.cos(an) * s * 0.62f, y + (float) Math.sin(an) * s * 0.62f,
                            x + (float) Math.cos(an) * s * 0.95f, y + (float) Math.sin(an) * s * 0.95f, p);
                }
                p.setStrokeWidth(1.6f * dp);
                c.drawCircle(x, y, s * 0.55f, p);
                break;
            case SPEAKER:
                P.reset(); P.moveTo(x - s, y - s * 0.35f); P.lineTo(x - s * 0.45f, y - s * 0.35f); P.lineTo(x + s * 0.1f, y - s * 0.85f);
                P.lineTo(x + s * 0.1f, y + s * 0.85f); P.lineTo(x - s * 0.45f, y + s * 0.35f); P.lineTo(x - s, y + s * 0.35f); P.close();
                c.drawPath(P, p);
                stroke(p, 1.4f * dp);
                R.set(x - s * 0.2f, y - s * 0.5f, x + s * 0.6f, y + s * 0.5f);
                c.drawArc(R, -50, 100, false, p);
                break;
            case PANEL:
                stroke(p, 1.6f * dp);
                c.drawRoundRect(x - s * 0.8f, y - s, x + s * 0.8f, y + s, s * 0.25f, s * 0.25f, p);
                c.drawLine(x - s * 0.8f, y - s * 0.35f, x + s * 0.8f, y - s * 0.35f, p);
                break;
            case NOTE:
                c.drawCircle(x - s * 0.35f, y + s * 0.6f, s * 0.38f, p);
                stroke(p, s * 0.2f);
                c.drawLine(x - s * 0.02f, y + s * 0.6f, x - s * 0.02f, y - s * 0.9f, p);
                c.drawLine(x - s * 0.02f, y - s * 0.9f, x + s * 0.62f, y - s * 0.55f, p);
                break;
            case PHONE:
                stroke(p, s * 0.5f);
                R.set(x - s * 0.85f, y - s * 0.85f, x + s * 0.85f, y + s * 0.85f);
                c.drawArc(R, 115, 130, false, p);
                break;
            case BOLT:
                P.reset(); P.moveTo(x + s * 0.18f, y - s); P.lineTo(x - s * 0.58f, y + s * 0.14f); P.lineTo(x - s * 0.02f, y + s * 0.14f);
                P.lineTo(x - s * 0.22f, y + s); P.lineTo(x + s * 0.58f, y - s * 0.16f); P.lineTo(x + s * 0.02f, y - s * 0.16f); P.close();
                c.drawPath(P, p); break;
            case MIC:
                c.drawRoundRect(x - s * 0.32f, y - s, x + s * 0.32f, y + s * 0.22f, s * 0.32f, s * 0.32f, p);
                stroke(p, s * 0.16f);
                R.set(x - s * 0.6f, y - s * 0.55f, x + s * 0.6f, y + s * 0.5f);
                c.drawArc(R, 10, 160, false, p);
                c.drawLine(x, y + s * 0.5f, x, y + s * 0.92f, p);
                break;
            case BELL:
                R.set(x - s * 0.72f, y - s * 0.9f, x + s * 0.72f, y + s * 0.6f);
                c.drawArc(R, 180, 180, true, p);
                c.drawRect(x - s * 0.72f, y - s * 0.16f, x + s * 0.72f, y + s * 0.5f, p);
                c.drawRoundRect(x - s * 0.9f, y + s * 0.42f, x + s * 0.9f, y + s * 0.6f, s * 0.08f, s * 0.08f, p);
                c.drawCircle(x, y + s * 0.82f, s * 0.18f, p);
                break;
            case HEADPHONES:
                stroke(p, s * 0.18f);
                R.set(x - s * 0.85f, y - s * 0.85f, x + s * 0.85f, y + s * 0.85f);
                c.drawArc(R, 180, 180, false, p);
                p.setStyle(Paint.Style.FILL);
                c.drawRoundRect(x - s * 0.95f, y + s * 0.05f, x - s * 0.5f, y + s * 0.85f, s * 0.15f, s * 0.15f, p);
                c.drawRoundRect(x + s * 0.5f, y + s * 0.05f, x + s * 0.95f, y + s * 0.85f, s * 0.15f, s * 0.15f, p);
                break;
            case STOPWATCH:
                stroke(p, s * 0.18f);
                c.drawCircle(x, y + s * 0.12f, s * 0.8f, p);
                c.drawLine(x, y + s * 0.12f, x + s * 0.35f, y - s * 0.25f, p);
                c.drawLine(x - s * 0.25f, y - s, x + s * 0.25f, y - s, p);
                break;
            default: break;
        }
        p.setStyle(Paint.Style.FILL);
    }

    private static void stroke(Paint p, float w) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
    }
}
