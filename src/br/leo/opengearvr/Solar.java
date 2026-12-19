package br.leo.opengearvr;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

/**
 * Maquete do sistema solar. Tamanhos e distâncias são comprimidos para caber à vista;
 * os dados mostrados nos rótulos são os reais (aproximados).
 */
final class Solar {
    static final int COUNT = 9;
    private static final float[] SUN = {0, 5.0f, -1.4f};
    private static final float[] RADIUS = {0.42f, 0.065f, 0.095f, 0.10f, 0.08f, 0.25f, 0.21f, 0.15f, 0.145f};
    static final float[] ORBIT = {0.75f, 1.05f, 1.4f, 1.75f, 2.4f, 3.05f, 3.65f, 4.2f};
    private static final float[] DAYS = {88, 225, 365, 687, 4333, 10759, 30687, 60190};
    private static final float[] START = {0.6f, 2.5f, 4.1f, 5.3f, 3.6f, 1.0f, 2.1f, 5.9f};
    private static final String[][] INFO = {
            {"Sol", "Estrela | 1,39 milhão km de diâmetro", "99,8% da massa do sistema"},
            {"Mercúrio", "4.879 km | ano de 88 dias", "O menor planeta"},
            {"Vênus", "12.104 km | ano de 225 dias", "O mais quente: cerca de 465 °C"},
            {"Terra", "12.742 km | ano de 365 dias", "71% coberta por água"},
            {"Marte", "6.779 km | ano de 687 dias", "O planeta vermelho"},
            {"Júpiter", "139.820 km | ano de 11,9 anos", "O maior planeta"},
            {"Saturno", "116.460 km | ano de 29,5 anos", "Famoso pelos anéis"},
            {"Urano", "50.724 km | ano de 84 anos", "Gira quase deitado"},
            {"Netuno", "49.244 km | ano de 165 anos", "Ventos de até 2.000 km/h"}};
    private static final float[] SPEEDS = {0, 0.3f, 1, 3, 8};

    /** x, y, z, raio de cada astro. */
    final float[] bodies = new float[COUNT * 4];
    final float[] camera = new float[3];
    final float[] label = new float[4];          // centro do rótulo e largura (0 = escondido)

    private volatile int hover = -1, focus = -1;
    private volatile int speed = 2;
    private float time, travel;
    private int traveling = -1, shown = -1;
    private long last;

    void restart() {
        time = 0;
        travel = 0;
        focus = traveling = hover = shown = -1;
        speed = 2;
        last = 0;
    }

    /** Toque: vai até o astro sob o olhar, ou volta à visão geral. */
    void tap() {
        if (focus >= 0) focus = -1;
        else if (hover >= 0) focus = hover;
    }

    /** Vai direto a um astro (usado nas capturas de teste). */
    void visit(int body) {
        focus = body;
    }

    /** Voltar: true se consumiu (saiu de um astro). */
    boolean back() {
        if (focus < 0) return false;
        focus = -1;
        return true;
    }

    void faster(int step) {
        speed = Math.max(0, Math.min(SPEEDS.length - 1, speed + step));
    }

    /** Atualiza posições. Devolve um rótulo novo quando o texto precisa mudar, senão null. */
    Bitmap update(float[] forward) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0 : Math.min(0.05f, (now - last) * 1e-9f);
        last = now;
        if (focus < 0) time += dt * SPEEDS[speed];
        for (int i = 0; i < COUNT; i++) {
            float x = SUN[0], y = SUN[1];
            if (i > 0) {
                double period = 40 * Math.sqrt(DAYS[i - 1] / 365.0);
                double a = START[i - 1] + time * 2 * Math.PI / period;
                x += ORBIT[i - 1] * (float) Math.cos(a);
                y += ORBIT[i - 1] * (float) Math.sin(a);
            }
            bodies[i * 4] = x;
            bodies[i * 4 + 1] = y;
            bodies[i * 4 + 2] = SUN[2];
            bodies[i * 4 + 3] = RADIUS[i];
        }

        // viagem suave até o astro escolhido
        if (focus >= 0) traveling = focus;
        travel += ((focus >= 0 ? 1 : 0) - travel) * Math.min(1, dt * 3);
        for (int k = 0; k < 3; k++) camera[k] = 0;
        if (traveling >= 0) {
            float r = RADIUS[traveling];
            camera[0] = bodies[traveling * 4] * travel;
            camera[1] = (bodies[traveling * 4 + 1] - r * 3.4f) * travel;
            camera[2] = bodies[traveling * 4 + 2] * travel;
        }

        // astro sob o olhar (só na visão geral)
        int best = -1;
        float bestAngle = 10;
        if (focus < 0 && travel < 0.05f) {
            for (int i = 0; i < COUNT; i++) {
                float x = bodies[i * 4], y = bodies[i * 4 + 1], z = bodies[i * 4 + 2];
                float d = (float) Math.sqrt(x * x + y * y + z * z);
                float cos = (forward[0] * x + forward[1] * y + forward[2] * z) / d;
                float angle = (float) Math.acos(Math.max(-1, Math.min(1, cos)));
                float margin = angle - (float) Math.atan(RADIUS[i] / d);
                if (margin < 0.05f && margin < bestAngle) {
                    bestAngle = margin;
                    best = i;
                }
            }
        }
        hover = best;

        int show = focus >= 0 ? focus : best;
        label[3] = 0;
        if (show >= 0) {
            if (focus >= 0) {
                label[0] = camera[0];
                label[1] = camera[1] + 1.5f;
                label[2] = camera[2] - 0.62f;
                label[3] = 1.15f;
            } else {
                float x = bodies[show * 4], y = bodies[show * 4 + 1], z = bodies[show * 4 + 2];
                float d = (float) Math.sqrt(x * x + y * y + z * z);
                label[0] = x;
                label[1] = y;
                label[2] = z + RADIUS[show] + d * 0.09f;
                label[3] = d * 0.36f;
            }
        }
        if (show == shown) return null;
        shown = show;
        return show < 0 ? null : draw(show);
    }

    private static Bitmap draw(int i) {
        Bitmap b = Bitmap.createBitmap(1024, 384, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xD0101426);
        c.drawRoundRect(new RectF(0, 0, 1024, 384), 40, 40, p);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Color.WHITE);
        p.setTextSize(120);
        c.drawText(INFO[i][0], 512, 150, p);
        p.setTextSize(58);
        p.setColor(0xFF8FD8E0);
        c.drawText(INFO[i][1], 512, 258, p);
        p.setColor(0xFFD0D6E8);
        c.drawText(INFO[i][2], 512, 338, p);
        return b;
    }
}
