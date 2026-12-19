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

/** Tiro ao alvo: mira com o olhar, toque atira. Rodadas de 60 s. */
final class Targets {
    static final int COUNT = 6;
    private static final float ROUND = 60;

    /** x, y, z, raio de cada alvo (raio 0 = escondido). */
    final float[] targets = new float[COUNT * 4];
    final float[] burst = {0, 0, 0, 9};      // centro e idade do último acerto (s)
    final float[] label = new float[4];      // centro do painel e largura

    private final float[] baseX = new float[COUNT], baseZ = new float[COUNT], dist = new float[COUNT];
    private final float[] swing = new float[COUNT], rate = new float[COUNT], wait = new float[COUNT];
    private final float[] radius = new float[COUNT];
    private final Random random = new Random();
    private SharedPreferences store;
    private ToneGenerator tone;

    private enum State { READY, PLAYING, OVER }

    private State state = State.READY;
    private volatile boolean trigger;
    private float time, left;
    private int score, best;
    private long last;
    private String shown = "";

    void restart(SharedPreferences prefs) {
        store = prefs;
        best = store.getInt("recorde", 0);
        state = State.READY;
        score = 0;
        trigger = false;
        last = 0;
        shown = "";
        burst[3] = 9;
        for (int i = 0; i < COUNT; i++) targets[i * 4 + 3] = 0;
    }

    void shoot() {
        trigger = true;
    }

    private void sound(int type, int ms) {
        if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 90);
        tone.startTone(type, ms);
    }

    private void spawn(int i) {
        dist[i] = 5 + random.nextFloat() * 6;
        baseX[i] = (random.nextFloat() - 0.5f) * 1.4f * dist[i];
        baseZ[i] = -0.6f + random.nextFloat() * 0.45f * dist[i];
        radius[i] = 0.28f + random.nextFloat() * 0.25f;
        // metade dos alvos se move, mais rápido conforme a rodada avança
        float progress = 1 - left / ROUND;
        swing[i] = random.nextBoolean() ? 0.6f + random.nextFloat() * 1.6f : 0;
        rate[i] = 0.7f + progress * 1.8f;
    }

    private void start() {
        state = State.PLAYING;
        left = ROUND;
        time = 0;
        score = 0;
        for (int i = 0; i < COUNT; i++) {
            spawn(i);
            wait[i] = i * 0.35f;
        }
        sound(ToneGenerator.TONE_PROP_ACK, 200);
    }

    private void fire(float[] f) {
        int hit = -1;
        float nearest = 1e9f, accuracy = 1;
        for (int i = 0; i < COUNT; i++) {
            float x = targets[i * 4], y = targets[i * 4 + 1], z = targets[i * 4 + 2], r = targets[i * 4 + 3];
            if (r <= 0) continue;
            float len = (float) Math.sqrt(x * x + y * y + z * z);
            float nx = x / len, ny = y / len, nz = z / len;
            float den = f[0] * nx + f[1] * ny + f[2] * nz;
            if (den <= 0.01f) continue;
            float t = len / den;
            float dx = f[0] * t - x, dy = f[1] * t - y, dz = f[2] * t - z;
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) / r;
            if (d <= 1 && t < nearest) {
                nearest = t;
                hit = i;
                accuracy = d;
            }
        }
        if (hit < 0) {
            sound(ToneGenerator.TONE_PROP_NACK, 90);
            return;
        }
        score += accuracy < 0.25f ? 10 : accuracy < 0.6f ? 5 : 3;
        sound(accuracy < 0.25f ? ToneGenerator.TONE_PROP_BEEP2 : ToneGenerator.TONE_PROP_BEEP, 120);
        System.arraycopy(targets, hit * 4, burst, 0, 3);
        burst[3] = 0;
        spawn(hit);
        wait[hit] = 0.6f;
    }

    /** Atualiza o jogo. Devolve um painel novo quando o texto muda, senão null. */
    Bitmap update(float[] forward) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0 : Math.min(0.05f, (now - last) * 1e-9f);
        last = now;
        burst[3] += dt;
        if (trigger) {
            trigger = false;
            if (state == State.PLAYING) fire(forward);
            else if (state == State.READY || burst[3] > 1) start();
        }
        if (state == State.PLAYING) {
            left -= dt;
            time += dt;
            for (int i = 0; i < COUNT; i++) {
                wait[i] -= dt;
                targets[i * 4] = baseX[i] + swing[i] * (float) Math.sin(time * rate[i] + i);
                targets[i * 4 + 1] = dist[i];
                targets[i * 4 + 2] = baseZ[i];
                targets[i * 4 + 3] = wait[i] > 0 ? 0 : radius[i];
            }
            if (left <= 0) {
                left = 0;
                state = State.OVER;
                burst[3] = 0;                 // evita recomeçar com um toque atrasado
                burst[1] = -10;
                if (score > best) {
                    best = score;
                    store.edit().putInt("recorde", best).apply();
                }
                for (int i = 0; i < COUNT; i++) targets[i * 4 + 3] = 0;
                sound(ToneGenerator.TONE_PROP_PROMPT, 500);
            }
        }

        boolean playing = state == State.PLAYING;
        label[0] = 0;
        label[1] = playing ? 6 : 3;
        label[2] = playing ? 3.2f : 0.15f;
        label[3] = playing ? 3.8f : 2.4f;
        String title, line, foot;
        if (state == State.READY) {
            title = "Tiro ao alvo";
            line = "Mire com o olhar e toque para atirar";
            foot = "Toque para começar  |  Recorde: " + best;
        } else if (playing) {
            title = score + " pontos";
            line = (int) Math.ceil(left) + " s";
            foot = "Recorde: " + best;
        } else {
            title = "Fim: " + score + " pontos";
            line = score >= best && score > 0 ? "Novo recorde!" : "Recorde: " + best;
            foot = "Toque para jogar de novo";
        }
        String text = title + "|" + line + "|" + foot;
        if (text.equals(shown)) return null;
        shown = text;
        return draw(title, line, foot);
    }

    private static Bitmap draw(String title, String line, String foot) {
        Bitmap b = Bitmap.createBitmap(1024, 384, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xD0101426);
        c.drawRoundRect(new RectF(0, 0, 1024, 384), 40, 40, p);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Color.WHITE);
        p.setTextSize(120);
        c.drawText(title, 512, 150, p);
        p.setTextSize(64);
        p.setColor(0xFFFFC060);
        c.drawText(line, 512, 250, p);
        p.setTextSize(50);
        p.setColor(0xFFD0D6E8);
        c.drawText(foot, 512, 338, p);
        return b;
    }
}
