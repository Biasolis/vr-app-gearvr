package br.leo.opengearvr;

import android.opengl.GLES20;
import android.opengl.Matrix;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Random;

/**
 * Montanha-russa em malha 3D. Desenha cada olho numa textura; a distorção da lente é
 * aplicada depois pelo shader WORLD. Mundo: X direita, Y frente, Z para cima, em metros.
 */
final class Coaster {
    /** Meia largura da imagem de cada olho (tangente do ângulo), igual à do shader. */
    static final float TAN = 1.55f;
    private static final int SIZE = 1152;
    private static final float IPD = 0.064f, GRAVITY = 9.8f;

    // Pontos de controle do trilho (x, y, altura). Circuito fechado.
    private static final float[][] POINTS = {
            {0, 0, 3}, {0, 30, 3}, {0, 60, 14}, {0, 90, 28}, {0, 112, 30},     // subida
            {4, 135, 5}, {22, 152, 3}, {45, 150, 16}, {62, 132, 5},           // queda e curva
            {66, 105, 18}, {60, 80, 6}, {70, 55, 14}, {88, 35, 5},
            {82, 8, 11}, {60, -6, 4}, {40, 12, 12}, {28, -12, 5}, {10, -26, 3}};

    private static final int STEPS = 1600;               // amostras do trilho
    private final float[][] path = new float[STEPS][3];
    private final float[] along = new float[STEPS + 1];  // distância acumulada
    private float length, distance, speed;
    private volatile boolean paused;
    private long last;

    private int program, vbo, vertices, fbo, depth;
    final int[] eyes = new int[2];
    private FloatBuffer build;

    Coaster() {
        for (int i = 0; i < STEPS; i++) spline(i * (float) POINTS.length / STEPS, path[i]);
        for (int i = 1; i <= STEPS; i++) {
            float[] a = path[i - 1], b = path[i % STEPS];
            along[i] = along[i - 1] + (float) Math.sqrt(sq(b[0] - a[0]) + sq(b[1] - a[1]) + sq(b[2] - a[2]));
        }
        length = along[STEPS];
    }

    void restart() {
        distance = 0;
        speed = 4;
        paused = false;
        last = 0;
    }

    void togglePause() {
        paused = !paused;
    }

    // ---------- Trilho ----------

    private static float sq(float v) {
        return v * v;
    }

    private static void spline(float u, float[] out) {
        int n = POINTS.length, i = (int) u;
        float t = u - i, t2 = t * t, t3 = t2 * t;
        float[] a = POINTS[(i + n - 1) % n], b = POINTS[i % n], c = POINTS[(i + 1) % n], d = POINTS[(i + 2) % n];
        for (int k = 0; k < 3; k++) {
            out[k] = 0.5f * (2 * b[k] + (c[k] - a[k]) * t + (2 * a[k] - 5 * b[k] + 4 * c[k] - d[k]) * t2
                    + (3 * b[k] - a[k] - 3 * c[k] + d[k]) * t3);
        }
    }

    /** Posição e eixos (direita, frente, cima) a uma distância s do início. */
    private void frame(float s, float[] pos, float[] right, float[] fwd, float[] up) {
        s = ((s % length) + length) % length;
        int lo = 0, hi = STEPS;
        while (hi - lo > 1) {
            int mid = (lo + hi) / 2;
            if (along[mid] <= s) lo = mid;
            else hi = mid;
        }
        float t = (s - along[lo]) / Math.max(1e-4f, along[lo + 1] - along[lo]);
        float[] a = path[lo], b = path[(lo + 1) % STEPS];
        // tangente suavizada com os vizinhos
        float[] p = path[(lo + STEPS - 3) % STEPS], q = path[(lo + 4) % STEPS];
        for (int k = 0; k < 3; k++) {
            pos[k] = a[k] + (b[k] - a[k]) * t;
            fwd[k] = q[k] - p[k];
        }
        normalize(fwd);
        right[0] = fwd[1];
        right[1] = -fwd[0];
        right[2] = 0;
        normalize(right);
        up[0] = right[1] * fwd[2] - right[2] * fwd[1];
        up[1] = right[2] * fwd[0] - right[0] * fwd[2];
        up[2] = right[0] * fwd[1] - right[1] * fwd[0];
    }

    private static void normalize(float[] v) {
        float n = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (n < 1e-6f) return;
        v[0] /= n;
        v[1] /= n;
        v[2] /= n;
    }

    // ---------- Malha ----------

    private void vertex(float[] p, float r, float g, float b) {
        build.put(p[0]).put(p[1]).put(p[2]).put(r).put(g).put(b);
        vertices++;
    }

    private void quad(float[] a, float[] b, float[] c, float[] d, float r, float g, float bl, float light) {
        float x = r * light, y = g * light, z = bl * light;
        vertex(a, x, y, z);
        vertex(b, x, y, z);
        vertex(c, x, y, z);
        vertex(a, x, y, z);
        vertex(c, x, y, z);
        vertex(d, x, y, z);
    }

    /** Barra de seção quadrada entre dois pontos. */
    private void beam(float[] a, float[] b, float w, float r, float g, float bl) {
        float[] dir = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        normalize(dir);
        float[] s = Math.abs(dir[2]) > 0.9f ? new float[]{1, 0, 0} : new float[]{dir[1], -dir[0], 0};
        normalize(s);
        float[] t = {s[1] * dir[2] - s[2] * dir[1], s[2] * dir[0] - s[0] * dir[2], s[0] * dir[1] - s[1] * dir[0]};
        float[][] ca = new float[4][3], cb = new float[4][3];
        float[][] signs = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
        for (int i = 0; i < 4; i++) {
            for (int k = 0; k < 3; k++) {
                float o = (s[k] * signs[i][0] + t[k] * signs[i][1]) * w / 2;
                ca[i][k] = a[k] + o;
                cb[i][k] = b[k] + o;
            }
        }
        float[] light = {1f, 0.75f, 0.5f, 0.65f};
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            quad(ca[i], ca[j], cb[j], cb[i], r, g, bl, light[i]);
        }
    }

    private void pyramid(float x, float y, float base, float half, float height, float r, float g, float b) {
        float[] top = {x, y, base + height};
        float[][] c = {{x - half, y - half, base}, {x + half, y - half, base},
                {x + half, y + half, base}, {x - half, y + half, base}};
        float[] light = {0.95f, 0.75f, 0.55f, 0.7f};
        for (int i = 0; i < 4; i++) {
            vertex(c[i], r * light[i], g * light[i], b * light[i]);
            vertex(c[(i + 1) % 4], r * light[i], g * light[i], b * light[i]);
            vertex(top, r * light[i] * 1.15f, g * light[i] * 1.15f, b * light[i] * 1.15f);
        }
    }

    private float distanceToTrack(float x, float y) {
        float best = 1e9f;
        for (int i = 0; i < STEPS; i += 8) best = Math.min(best, sq(path[i][0] - x) + sq(path[i][1] - y));
        return (float) Math.sqrt(best);
    }

    private void buildMesh() {
        build = ByteBuffer.allocateDirect(200_000 * 24).order(ByteOrder.nativeOrder()).asFloatBuffer();
        vertices = 0;
        Random random = new Random(7);

        // chão em xadrez suave
        for (int x = -12; x < 20; x++) {
            for (int y = -12; y < 22; y++) {
                float shade = 0.9f + random.nextFloat() * 0.2f;
                float x0 = x * 12, y0 = y * 12;
                quad(new float[]{x0, y0, 0}, new float[]{x0 + 12, y0, 0}, new float[]{x0 + 12, y0 + 12, 0},
                        new float[]{x0, y0 + 12, 0}, 0.23f, 0.5f, 0.22f, shade);
            }
        }
        // lago no meio do circuito
        quad(new float[]{14, 40, 0.05f}, new float[]{48, 40, 0.05f}, new float[]{48, 118, 0.05f},
                new float[]{14, 118, 0.05f}, 0.15f, 0.4f, 0.65f, 1f);

        // árvores longe do trilho
        for (int i = 0; i < 420; i++) {
            float x = -90 + random.nextFloat() * 260, y = -100 + random.nextFloat() * 340;
            if (distanceToTrack(x, y) < 6 || (x > 12 && x < 50 && y > 38 && y < 120)) continue;
            float h = 3 + random.nextFloat() * 5;
            beam(new float[]{x, y, 0}, new float[]{x, y, h * 0.3f}, 0.4f, 0.35f, 0.22f, 0.12f);
            pyramid(x, y, h * 0.25f, h * 0.28f, h, 0.1f, 0.35f + random.nextFloat() * 0.2f, 0.18f);
        }
        // montanhas ao redor
        for (int i = 0; i < 26; i++) {
            double a = i * Math.PI * 2 / 26;
            float h = 30 + random.nextFloat() * 45;
            pyramid((float) (30 + Math.cos(a) * 190), (float) (60 + Math.sin(a) * 210), 0,
                    30 + random.nextFloat() * 15, h, 0.4f, 0.45f, 0.55f);
        }
        // bandeirolas coloridas no céu
        for (int i = 0; i < 40; i++) {
            float x = -60 + random.nextFloat() * 200, y = -60 + random.nextFloat() * 280;
            float z = 25 + random.nextFloat() * 30;
            float r = random.nextFloat(), g = random.nextFloat(), b = random.nextFloat();
            pyramid(x, y, z, 1.2f, 1.8f, 0.5f + r / 2, 0.3f + g / 2, 0.3f + b / 2);
            pyramid(x, y, z, 1.2f, -2.4f, 0.5f + r / 2, 0.3f + g / 2, 0.3f + b / 2);
        }

        // trilho: dois trilhos vermelhos, viga central, dormentes e pilares
        float[] pos = new float[3], right = new float[3], fwd = new float[3], up = new float[3];
        float[] prevL = null, prevR = null, prevC = null;
        float step = length / (int) (length / 0.9f);
        int n = Math.round(length / step);
        for (int i = 0; i <= n; i++) {
            frame(i * step, pos, right, fwd, up);
            float[] l = new float[3], r = new float[3], c = new float[3];
            for (int k = 0; k < 3; k++) {
                l[k] = pos[k] - right[k] * 0.55f;
                r[k] = pos[k] + right[k] * 0.55f;
                c[k] = pos[k] - up[k] * 0.35f;
            }
            if (prevL != null) {
                beam(prevL, l, 0.12f, 0.95f, 0.18f, 0.15f);
                beam(prevR, r, 0.12f, 0.95f, 0.18f, 0.15f);
                beam(prevC, c, 0.26f, 0.95f, 0.75f, 0.15f);
            }
            beam(l, c, 0.08f, 0.55f, 0.55f, 0.6f);
            beam(r, c, 0.08f, 0.55f, 0.55f, 0.6f);
            if (i % 7 == 0 && c[2] > 0.8f) {
                beam(new float[]{c[0], c[1], 0}, c, 0.35f, 0.85f, 0.87f, 0.92f);
            }
            prevL = l;
            prevR = r;
            prevC = c;
        }
        // estação de partida
        for (int side = -1; side <= 1; side += 2) {
            for (int y = 0; y <= 12; y += 6) {
                beam(new float[]{side * 2.2f, y, 0}, new float[]{side * 2.2f, y, 6.5f}, 0.3f, 0.9f, 0.9f, 0.9f);
            }
        }
        quad(new float[]{-2.8f, -1, 6.5f}, new float[]{2.8f, -1, 6.5f}, new float[]{2.8f, 13, 6.5f},
                new float[]{-2.8f, 13, 6.5f}, 0.2f, 0.35f, 0.75f, 1f);
    }

    // ---------- OpenGL ----------

    private static int compile(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        return s;
    }

    void init() {
        program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, compile(GLES20.GL_VERTEX_SHADER,
                "uniform mat4 mvp; uniform vec3 eye; attribute vec3 p; attribute vec3 c; varying vec4 col;\n"
                + "void main(){ gl_Position=mvp*vec4(p,1.0);\n"
                + "  float fog=clamp((distance(p,eye)-60.0)/260.0,0.0,0.85);\n"
                + "  col=vec4(mix(c,vec3(0.62,0.75,0.92),fog),1.0); }\n"));
        GLES20.glAttachShader(program, compile(GLES20.GL_FRAGMENT_SHADER,
                "precision mediump float; varying vec4 col; void main(){ gl_FragColor=col; }\n"));
        GLES20.glBindAttribLocation(program, 0, "p");
        GLES20.glBindAttribLocation(program, 1, "c");
        GLES20.glLinkProgram(program);

        buildMesh();
        build.position(0);
        int[] id = new int[2];
        GLES20.glGenBuffers(1, id, 0);
        vbo = id[0];
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, vertices * 24, build, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        build = null;

        GLES20.glGenTextures(2, eyes, 0);
        for (int e : eyes) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, e);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGB, SIZE, SIZE, 0, GLES20.GL_RGB,
                    GLES20.GL_UNSIGNED_BYTE, null);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        }
        GLES20.glGenRenderbuffers(1, id, 0);
        depth = id[0];
        GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, depth);
        // 0x81A6 = GL_DEPTH_COMPONENT24_OES: evita trilhos piscando ao longe
        GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, 0x81A6, SIZE, SIZE);
        GLES20.glGenFramebuffers(1, id, 0);
        fbo = id[0];
        Log.i("OpenGearVR", "montanha-russa: " + vertices + " vertices, " + Math.round(length) + " m");
    }

    /** Avança o carrinho e desenha os dois olhos. r, u, f: eixos da cabeça (x direita, y frente, z cima). */
    void render(float[] r, float[] u, float[] f) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0 : Math.min(0.05f, (now - last) * 1e-9f);
        last = now;
        float[] pos = new float[3], right = new float[3], fwd = new float[3], up = new float[3];
        frame(distance, pos, right, fwd, up);
        if (!paused) {
            // subida puxada por corrente; depois a velocidade vem da altura (energia)
            float target;
            if (distance < 112) {
                target = 6;
            } else if (distance > length - 25) {
                target = 4;                                                  // freios na estação
            } else {
                target = (float) Math.sqrt(Math.max(36, 2 * GRAVITY * 0.85f * (31 - pos[2])));
            }
            speed += (target - speed) * Math.min(1, dt * 2.5f);
            distance = (distance + speed * dt) % length;
            frame(distance, pos, right, fwd, up);
        }

        float[] head = new float[3], look = new float[3], top = new float[3], side = new float[3];
        for (int k = 0; k < 3; k++) {
            head[k] = pos[k] + up[k] * 1.25f;
            look[k] = right[k] * f[0] + fwd[k] * f[1] + up[k] * f[2];
            top[k] = right[k] * u[0] + fwd[k] * u[1] + up[k] * u[2];
            side[k] = right[k] * r[0] + fwd[k] * r[1] + up[k] * r[2];
        }

        float near = 0.2f;
        float[] projection = new float[16], view = new float[16], mvp = new float[16];
        Matrix.frustumM(projection, 0, -TAN * near, TAN * near, -TAN * near, TAN * near, near, 700);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
        GLES20.glViewport(0, 0, SIZE, SIZE);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glUseProgram(program);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glEnableVertexAttribArray(1);
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, 24, 0);
        GLES20.glVertexAttribPointer(1, 3, GLES20.GL_FLOAT, false, 24, 12);
        for (int i = 0; i < 2; i++) {
            float o = (i == 0 ? -0.5f : 0.5f) * IPD;
            float ex = head[0] + side[0] * o, ey = head[1] + side[1] * o, ez = head[2] + side[2] * o;
            Matrix.setLookAtM(view, 0, ex, ey, ez, ex + look[0], ey + look[1], ez + look[2],
                    top[0], top[1], top[2]);
            Matrix.multiplyMM(mvp, 0, projection, 0, view, 0);
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                    GLES20.GL_TEXTURE_2D, eyes[i], 0);
            GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER, GLES20.GL_DEPTH_ATTACHMENT,
                    GLES20.GL_RENDERBUFFER, depth);
            GLES20.glClearColor(0.55f, 0.72f, 0.95f, 1);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "mvp"), 1, false, mvp, 0);
            GLES20.glUniform3f(GLES20.glGetUniformLocation(program, "eye"), ex, ey, ez);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertices);
        }
        GLES20.glDisableVertexAttribArray(1);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
    }
}
