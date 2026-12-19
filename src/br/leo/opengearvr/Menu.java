package br.leo.opengearvr;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Launcher: título, grade 3x3 de blocos e barra inferior. É exibido como um painel de
 * PANEL_W x PANEL_H metros a DIST metros, centrado na altura PANEL_Z.
 */
final class Menu {
    static final int WIDTH = 1536, HEIGHT = 1280;
    static final float PANEL_W = 2.8f, PANEL_H = PANEL_W * HEIGHT / WIDTH, PANEL_Z = -0.2f, DIST = 2.1f;
    static final int DOCK = 100;          // índices 100..103 são os botões da barra
    private static final int PER_PAGE = 9, TOP = 160, TILE_W = 460, TILE_H = 220, GAP = 24, LEFT = 54;
    private static final int DOCK_Y = 1085, DOCK_R = 72, DOCK_STEP = 260;
    private static final String[] DOCK_NAMES = {"Página inicial", "Biblioteca", "Navegador", "Ajustes"};

    static final int RED = 0xFFE0283C, PURPLE = 0xFF8E2C9E, BLUE = 0xFF1291D0, GREEN = 0xFF1F8F63,
            ORANGE = 0xFFD97A1C, DARK = 0xFF232B3D;

    private static final class Tile {
        String label;
        int color;
        Runnable action;
    }

    private final List<Tile> tiles = new ArrayList<>();
    private String title = "";
    private int page, section;
    final Runnable[] dock = new Runnable[4];

    void clear(String newTitle, int newSection) {
        title = newTitle;
        section = newSection;
        tiles.clear();
        page = 0;
    }

    void add(String label, int color, Runnable action) {
        Tile t = new Tile();
        t.label = label;
        t.color = color;
        t.action = action;
        tiles.add(t);
    }

    Runnable action(int index) {
        if (index >= DOCK && index < DOCK + dock.length) return dock[index - DOCK];
        return index >= 0 && index < tiles.size() ? tiles.get(index).action : null;
    }

    private int pages() {
        return Math.max(1, (tiles.size() + PER_PAGE - 1) / PER_PAGE);
    }

    void turnPage(int step) {
        page = Math.floorMod(page + step, pages());
    }

    /** Item sob o olhar ou -1. */
    int hit(float[] forward) {
        if (forward[1] <= 0) return -1;
        float t = DIST / forward[1];
        float x = (forward[0] * t / PANEL_W + 0.5f) * WIDTH;
        float y = (0.5f - (forward[2] * t - PANEL_Z) / PANEL_H) * HEIGHT;
        for (int i = 0; i < 4; i++) {
            float cx = WIDTH / 2f + (i - 1.5f) * DOCK_STEP;
            if (Math.abs(x - cx) < 120 && y > DOCK_Y - DOCK_R - 10 && y < DOCK_Y + DOCK_R + 70) return DOCK + i;
        }
        int col = (int) Math.floor((x - LEFT) / (TILE_W + GAP));
        int row = (int) Math.floor((y - TOP) / (TILE_H + GAP));
        if (col < 0 || col > 2 || row < 0 || row > 2) return -1;
        int index = page * PER_PAGE + row * 3 + col;
        return index < tiles.size() ? index : -1;
    }

    Bitmap draw(int hover) {
        Bitmap b = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTextAlign(Paint.Align.CENTER);

        // título
        p.setColor(0xC8101015);
        c.drawRoundRect(new RectF(WIDTH / 2f - 360, 30, WIDTH / 2f + 360, 130), 18, 18, p);
        p.setColor(Color.WHITE);
        p.setTextSize(62);
        c.drawText(title, WIDTH / 2f, 102, p);

        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        for (int k = 0; k < PER_PAGE; k++) {
            int i = page * PER_PAGE + k;
            if (i >= tiles.size()) break;
            Tile tile = tiles.get(i);
            float x = LEFT + (k % 3) * (TILE_W + GAP), y = TOP + (k / 3) * (TILE_H + GAP);
            RectF box = new RectF(x, y, x + TILE_W, y + TILE_H);
            if (i == hover) box.inset(-12, -12);
            p.setShader(new LinearGradient(box.left, box.top, box.right, box.bottom,
                    tile.color, shade(tile.color), Shader.TileMode.CLAMP));
            c.drawRoundRect(box, 14, 14, p);
            p.setShader(null);
            if (i == hover) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(9);
                p.setColor(Color.WHITE);
                c.drawRoundRect(box, 14, 14, p);
                p.setStyle(Paint.Style.FILL);
            }
            p.setColor(Color.WHITE);
            p.setTextSize(48);
            String text = TextUtils.ellipsize(tile.label, p, TILE_W - 40, TextUtils.TruncateAt.MIDDLE).toString();
            c.drawText(text, x + TILE_W / 2f, y + TILE_H / 2f + 17, p);
        }
        p.setTypeface(Typeface.DEFAULT);

        // pontos de página
        if (pages() > 1) {
            for (int i = 0; i < pages(); i++) {
                p.setColor(i == page ? Color.WHITE : 0x80FFFFFF);
                c.drawCircle(WIDTH / 2f + (i - (pages() - 1) / 2f) * 48, 935, i == page ? 13 : 9, p);
            }
        }

        // barra inferior
        for (int i = 0; i < 4; i++) {
            float cx = WIDTH / 2f + (i - 1.5f) * DOCK_STEP;
            boolean on = hover == DOCK + i, current = section == i;
            p.setColor(on ? 0xFFEDEDED : current ? 0xFF8C8C8C : 0xE0141416);
            c.drawCircle(cx, DOCK_Y, on ? DOCK_R + 8 : DOCK_R, p);
            icon(c, i, cx, DOCK_Y, on ? 0xFF141416 : Color.WHITE);
            p.setColor(Color.WHITE);
            p.setTextSize(50);
            p.setShadowLayer(6, 0, 2, Color.BLACK);
            c.drawText(DOCK_NAMES[i], cx, DOCK_Y + DOCK_R + 56, p);
            p.clearShadowLayer();
        }
        return b;
    }

    private static int shade(int color) {
        return Color.rgb(Color.red(color) / 2, Color.green(color) / 2, Color.blue(color) / 2);
    }

    // Ícones: casa, livro aberto e controles deslizantes.
    private static void icon(Canvas c, int which, float x, float y, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(8);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path path = new Path();
        if (which == 0) {
            path.moveTo(x - 32, y - 2);
            path.lineTo(x, y - 32);
            path.lineTo(x + 32, y - 2);
            path.lineTo(x + 32, y + 30);
            path.lineTo(x - 32, y + 30);
            path.close();
        } else if (which == 1) {
            path.moveTo(x, y - 20);
            path.lineTo(x - 36, y - 30);
            path.lineTo(x - 36, y + 22);
            path.lineTo(x, y + 32);
            path.lineTo(x + 36, y + 22);
            path.lineTo(x + 36, y - 30);
            path.lineTo(x, y - 20);
            path.lineTo(x, y + 32);
        } else if (which == 2) {                       // globo
            path.addCircle(x, y, 34, Path.Direction.CW);
            path.addOval(x - 15, y - 34, x + 15, y + 34, Path.Direction.CW);
            path.moveTo(x - 34, y);
            path.lineTo(x + 34, y);
        } else {
            for (int i = -1; i <= 1; i++) {
                path.moveTo(x - 32, y + i * 22);
                path.lineTo(x + 32, y + i * 22);
                path.addCircle(x + (i == 0 ? 14 : -12), y + i * 22, 7, Path.Direction.CW);
            }
        }
        c.drawPath(path, p);
    }
}
