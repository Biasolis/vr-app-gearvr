package br.leo.opengearvr;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.media.ToneGenerator;

import java.util.Random;

/** Personagem numa ilha, controlado pelo touchpad: pegar moedas e fugir dos inimigos. */
final class Island {
    static final int BALLS = 20;
    private static final int BODY = 0, ROCKS = 4, COINS = 9, FOES = 17;
    private static final float ROUND = 90, CX = 0, CY = 4.6f, RADIUS = 3.2f;
    static final float GROUND = -1.8f;

    /** x, y, z, raio de cada esfera; kind diz o que é cada uma. */
    final float[] balls = new float[BALLS * 4];
    final float[] kind = new float[BALLS];
    final float[] heading = {0, -1};
    final float[] label = new float[4];

    private final Random random = new Random();
    private SharedPreferences store;
    private ToneGenerator tone;

    private enum State { READY, PLAYING, OVER }

    private State state = State.READY;
    private float x, y, height, fall, left, hurt, walk, overFor;
    private int score, best;
    private long last;
    private volatile float stickX, stickY;
    private volatile boolean press;
    private final float[] foeX = new float[3], foeY = new float[3], foeDir = new float[3];
    private String shown = "";

    void restart(SharedPreferences prefs) {
        store = prefs;
        best = store.getInt("recordeIlha", 0);
        state = State.READY;
        x = CX;
        y = CY - 1;
        height = fall = hurt = 0;
        score = 0;
        stickX = stickY = 0;
        press = false;
        last = 0;
        shown = "";
        heading[0] = 0;
        heading[1] = -1;
        // corpo: tronco, cabeça, dois pés
        for (int i = 0; i < 4; i++) kind[i] = i == 0 ? 1 : i == 1 ? 2 : 3;
        float[][] rocks = {{-1.9f, 5.6f, 0.4f}, {1.7f, 3.6f, 0.32f}, {0.6f, 6.3f, 0.45f},
                {-1.4f, 2.9f, 0.25f}, {2.3f, 5.4f, 0.3f}};
        for (int i = 0; i < 5; i++) {
            set(ROCKS + i, rocks[i][0], rocks[i][1], GROUND + rocks[i][2] * 0.5f, rocks[i][2]);
            kind[ROCKS + i] = 4;
        }
        for (int i = 0; i < 8; i++) {
            kind[COINS + i] = 5;
            placeCoin(i);
        }
        for (int i = 0; i < 3; i++) {
            kind[FOES + i] = 6;
            foeX[i] = CX - 2 + i * 2;
            foeY[i] = CY + 1.8f;
            foeDir[i] = random.nextFloat() * 6.28f;
        }
    }

    /** Deslocamento acumulado do dedo desde que encostou (frente = x negativo, cima = y negativo). */
    void drag(float dx, float dy) {
        stickX = dx;
        stickY = dy;
    }

    void release() {
        stickX = stickY = 0;
    }

    /** Toque curto: começa a partida ou pula. */
    void tap() {
        press = true;
    }

    private void set(int i, float px, float py, float pz, float r) {
        balls[i * 4] = px;
        balls[i * 4 + 1] = py;
        balls[i * 4 + 2] = pz;
        balls[i * 4 + 3] = r;
    }

    private void placeCoin(int i) {
        for (int attempt = 0; attempt < 30; attempt++) {
            double a = random.nextFloat() * 6.283, d = Math.sqrt(random.nextFloat()) * (RADIUS - 0.35);
            float px = CX + (float) (Math.cos(a) * d), py = CY + (float) (Math.sin(a) * d);
            boolean free = Math.hypot(px - x, py - y) > 1.0;
            for (int k = 0; k < 5 && free; k++) {
                free = Math.hypot(px - balls[(ROCKS + k) * 4], py - balls[(ROCKS + k) * 4 + 1]) > 0.65;
            }
            set(COINS + i, px, py, GROUND + 0.22f, 0.12f);
            if (free) return;
        }
    }

    private void sound(int type, int ms) {
        if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 80);
        tone.startTone(type, ms);
    }

    /** Atualiza o jogo. Devolve um painel novo quando o texto muda, senão null. */
    Bitmap update(float[] gaze) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0 : Math.min(0.05f, (now - last) * 1e-9f);
        last = now;
        overFor += dt;

        if (press) {
            press = false;
            if (state == State.PLAYING) {
                if (height <= 0) {
                    fall = 3.6f;
                    sound(ToneGenerator.TONE_PROP_BEEP, 60);
                }
            } else if (state == State.READY || overFor > 1) {
                if (state == State.OVER) restart(store);
                state = State.PLAYING;
                left = ROUND;
                sound(ToneGenerator.TONE_PROP_ACK, 200);
            }
        }

        // direção: "frente" no touchpad é para onde o usuário está olhando
        float gx = gaze[0], gy = gaze[1];
        float n = (float) Math.hypot(gx, gy);
        if (n < 0.1f) {
            gx = 0;
            gy = 1;
            n = 1;
        }
        gx /= n;
        gy /= n;
        float ahead = clamp(-stickX / 120f), side = clamp(stickY / 120f);
        float mx = gx * ahead + gy * side, my = gy * ahead - gx * side;
        float speed = (float) Math.hypot(mx, my);
        if (speed > 1) {
            mx /= speed;
            my /= speed;
            speed = 1;
        }
        if (speed > 0.1f) {
            heading[0] = mx / speed;
            heading[1] = my / speed;
            x += mx * 2.4f * dt;
            y += my * 2.4f * dt;
            walk += speed * dt * 11;
        }

        // pulo
        height += fall * dt;
        fall -= 11 * dt;
        if (height <= 0) {
            height = 0;
            fall = 0;
        }

        // limites da ilha e pedras
        float d = (float) Math.hypot(x - CX, y - CY);
        if (d > RADIUS - 0.2f) {
            x = CX + (x - CX) / d * (RADIUS - 0.2f);
            y = CY + (y - CY) / d * (RADIUS - 0.2f);
        }
        for (int i = 0; i < 5; i++) {
            float rx = balls[(ROCKS + i) * 4], ry = balls[(ROCKS + i) * 4 + 1], rr = balls[(ROCKS + i) * 4 + 3] + 0.17f;
            float dist = (float) Math.hypot(x - rx, y - ry);
            if (dist < rr && dist > 0.001f && height < balls[(ROCKS + i) * 4 + 3]) {
                x = rx + (x - rx) / dist * rr;
                y = ry + (y - ry) / dist * rr;
            }
        }

        hurt -= dt;
        for (int i = 0; i < 3; i++) {
            if (state == State.PLAYING) {
                foeDir[i] += (random.nextFloat() - 0.5f) * dt * 5;
                float pace = 0.6f + 0.5f * (1 - left / ROUND);
                foeX[i] += Math.cos(foeDir[i]) * pace * dt;
                foeY[i] += Math.sin(foeDir[i]) * pace * dt;
                if (Math.hypot(foeX[i] - CX, foeY[i] - CY) > RADIUS - 0.3f) {
                    foeDir[i] = (float) Math.atan2(CY - foeY[i], CX - foeX[i]);
                }
                if (hurt <= 0 && height < 0.3f && Math.hypot(x - foeX[i], y - foeY[i]) < 0.42f) {
                    hurt = 1.5f;
                    score = Math.max(0, score - 3);
                    sound(ToneGenerator.TONE_PROP_NACK, 250);
                }
            }
            set(FOES + i, foeX[i], foeY[i], GROUND + 0.2f + 0.04f * (float) Math.sin(overFor * 6 + i), 0.22f);
        }
        for (int i = 0; i < 8; i++) {
            int c = (COINS + i) * 4;
            if (state == State.PLAYING && height < 0.6f && Math.hypot(x - balls[c], y - balls[c + 1]) < 0.33f) {
                score++;
                sound(ToneGenerator.TONE_PROP_BEEP2, 80);
                placeCoin(i);
            }
            balls[c + 2] = GROUND + 0.22f + 0.05f * (float) Math.sin(overFor * 3 + i);
        }

        // boneco (pisca quando atingido)
        float blink = hurt > 0 && ((int) (hurt * 10)) % 2 == 0 ? 0 : 1;
        float base = GROUND + height;
        float step = speed > 0.1f && height <= 0 ? (float) Math.sin(walk) * 0.09f : 0;
        float sx = heading[1], sy = -heading[0];
        set(BODY, x, y, base + 0.27f, 0.17f * blink);
        set(1, x, y, base + 0.52f, 0.14f * blink);
        set(2, x + sx * 0.1f + heading[0] * step, y + sy * 0.1f + heading[1] * step, base + 0.07f, 0.075f * blink);
        set(3, x - sx * 0.1f - heading[0] * step, y - sy * 0.1f - heading[1] * step, base + 0.07f, 0.075f * blink);

        if (state == State.PLAYING) {
            left -= dt;
            if (left <= 0) {
                left = 0;
                state = State.OVER;
                overFor = 0;
                if (score > best) {
                    best = score;
                    store.edit().putInt("recordeIlha", best).apply();
                }
                sound(ToneGenerator.TONE_PROP_PROMPT, 500);
            }
        }
        return panel();
    }

    private static float clamp(float v) {
        return Math.max(-1, Math.min(1, v));
    }

    private Bitmap panel() {
        boolean playing = state == State.PLAYING;
        label[0] = 0;
        label[1] = playing ? 8.2f : 5;
        label[2] = playing ? 1.4f : 0.3f;
        label[3] = playing ? 4.2f : 3.6f;
        String title, line, foot;
        if (state == State.READY) {
            title = "Ilha das moedas";
            line = "Deslize e segure para andar, toque para pular";
            foot = "Toque para começar  |  Recorde: " + best;
        } else if (playing) {
            title = score + " moedas";
            line = (int) Math.ceil(left) + " s";
            foot = "Recorde: " + best;
        } else {
            title = "Fim: " + score + " moedas";
            line = score >= best && score > 0 ? "Novo recorde!" : "Recorde: " + best;
            foot = "Toque para jogar de novo";
        }
        String text = title + "|" + line + "|" + foot;
        if (text.equals(shown)) return null;
        shown = text;
        Bitmap b = Bitmap.createBitmap(1024, 384, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xD0101426);
        c.drawRoundRect(new RectF(0, 0, 1024, 384), 40, 40, p);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Color.WHITE);
        p.setTextSize(110);
        c.drawText(title, 512, 145, p);
        p.setColor(0xFFFFC060);
        p.setTextSize(64);
        while (p.measureText(line) > 980) p.setTextSize(p.getTextSize() - 2);
        c.drawText(line, 512, 250, p);
        p.setTextSize(50);
        p.setColor(0xFFD0D6E8);
        c.drawText(foot, 512, 338, p);
        return b;
    }
}
