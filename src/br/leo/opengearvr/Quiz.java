package br.leo.opengearvr;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Jogo de perguntas: 10 por rodada, resposta pelo olhar + toque, teclado virtual para o
 * nome no ranking. Usa o mesmo painel (tamanho e distância) do launcher.
 */
final class Quiz {
    private static final int ROUND = 10, SECONDS = 20;

    // pergunta, resposta certa, três erradas
    private static final String[][] BANK = {
            {"Qual é o maior planeta do sistema solar?", "Júpiter", "Saturno", "Netuno", "Terra"},
            {"Qual planeta é conhecido como planeta vermelho?", "Marte", "Vênus", "Mercúrio", "Júpiter"},
            {"Qual é a capital da Austrália?", "Camberra", "Sydney", "Melbourne", "Perth"},
            {"Qual é a capital do Canadá?", "Ottawa", "Toronto", "Vancouver", "Montreal"},
            {"Em que ano o homem pisou na Lua pela primeira vez?", "1969", "1959", "1972", "1981"},
            {"Qual é o símbolo químico do ouro?", "Au", "Ag", "Go", "Or"},
            {"Qual é o símbolo químico do ferro?", "Fe", "F", "Ir", "Fr"},
            {"Quantos ossos tem um adulto, aproximadamente?", "206", "150", "312", "98"},
            {"Qual é o maior oceano da Terra?", "Pacífico", "Atlântico", "Índico", "Ártico"},
            {"Quem pintou a Mona Lisa?", "Leonardo da Vinci", "Michelangelo", "Rafael", "Van Gogh"},
            {"Quem escreveu Dom Casmurro?", "Machado de Assis", "José de Alencar", "Jorge Amado", "Eça de Queirós"},
            {"Qual é o maior animal do planeta?", "Baleia-azul", "Elefante-africano", "Girafa", "Tubarão-baleia"},
            {"Quantos lados tem um hexágono?", "6", "5", "7", "8"},
            {"Quanto é 7 x 8?", "56", "54", "64", "48"},
            {"Qual é a raiz quadrada de 144?", "12", "14", "11", "16"},
            {"Que gás as plantas absorvem na fotossíntese?", "Gás carbônico", "Oxigênio", "Nitrogênio", "Hélio"},
            {"Em que país fica Machu Picchu?", "Peru", "México", "Bolívia", "Chile"},
            {"Qual país sediou a Copa do Mundo de 2014?", "Brasil", "Rússia", "África do Sul", "Alemanha"},
            {"Quantas vezes o Brasil venceu a Copa do Mundo masculina?", "5", "4", "6", "3"},
            {"Quantos jogadores um time de futebol tem em campo?", "11", "10", "9", "12"},
            {"Qual é a velocidade aproximada da luz?", "300 mil km/s", "30 mil km/s", "3 mil km/s", "3 milhões km/s"},
            {"Qual metal é líquido à temperatura ambiente?", "Mercúrio", "Chumbo", "Alumínio", "Zinco"},
            {"Qual é o maior estado do Brasil em área?", "Amazonas", "Pará", "Mato Grosso", "Minas Gerais"},
            {"Qual é a capital do Japão?", "Tóquio", "Osaka", "Kyoto", "Seul"},
            {"Quantos minutos há em um dia?", "1440", "1240", "3600", "960"},
            {"Qual órgão bombeia o sangue?", "Coração", "Pulmão", "Fígado", "Rim"},
            {"Qual empresa criou o Gear VR junto com a Oculus?", "Samsung", "Sony", "LG", "Google"},
            {"O que significa a sigla VR?", "Realidade virtual", "Vídeo remoto", "Visão rápida", "Voz e rede"},
            {"Qual é o satélite natural da Terra?", "Lua", "Titã", "Europa", "Fobos"},
            {"A água pura ferve a quantos graus ao nível do mar?", "100 °C", "90 °C", "110 °C", "80 °C"}};

    private enum State { START, QUESTION, ANSWERED, NAME, END }

    private static final class Button {
        RectF box;
        String text, id;
        int color;
    }

    private final List<Button> buttons = new ArrayList<>();
    private final List<Integer> order = new ArrayList<>();
    private final List<String> options = new ArrayList<>();
    private SharedPreferences store;
    private ToneGenerator tone;
    private State state = State.START;
    private int number, score, right, hover = -1, chosen = -1;
    private float left, pause;
    private long last;
    private final StringBuilder name = new StringBuilder();
    private volatile boolean trigger;
    private boolean dirty;
    private int shownSecond;

    void restart(SharedPreferences prefs) {
        store = prefs;
        state = State.START;
        trigger = false;
        last = 0;
        dirty = true;
        layout();
    }

    /** Abre direto uma tela (usado nas capturas de teste). */
    void preview(boolean keyboard) {
        if (keyboard) {
            score = 850;
            state = State.NAME;
            name.setLength(0);
            name.append("LEO");
            layout();
        } else {
            newRound();
        }
    }

    void select() {
        trigger = true;
    }

    private void sound(int type) {
        if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 80);
        tone.startTone(type, 180);
    }

    private void newRound() {
        order.clear();
        for (int i = 0; i < BANK.length; i++) order.add(i);
        Collections.shuffle(order);
        number = score = right = 0;
        ask();
    }

    private void ask() {
        String[] q = BANK[order.get(number)];
        options.clear();
        Collections.addAll(options, q[1], q[2], q[3], q[4]);
        Collections.shuffle(options);
        state = State.QUESTION;
        left = SECONDS;
        chosen = -1;
        layout();
    }

    private void answer(int option) {
        chosen = option;
        boolean ok = option >= 0 && options.get(option).equals(BANK[order.get(number)][1]);
        if (ok) {
            right++;
            score += 100 + (int) left * 5;
        }
        sound(ok ? ToneGenerator.TONE_PROP_BEEP2 : ToneGenerator.TONE_PROP_NACK);
        state = State.ANSWERED;
        pause = 2.0f;
        layout();
    }

    private void finish() {
        List<String> ranking = ranking();
        boolean enters = score > 0 && (ranking.size() < 5 || score > points(ranking.get(ranking.size() - 1)));
        state = enters ? State.NAME : State.END;
        name.setLength(0);
        sound(ToneGenerator.TONE_PROP_PROMPT);
        layout();
    }

    private static int points(String line) {
        return Integer.parseInt(line.substring(0, line.indexOf(';')));
    }

    private List<String> ranking() {
        List<String> out = new ArrayList<>();
        for (String line : store.getString("ranking", "").split("\n")) if (!line.isEmpty()) out.add(line);
        return out;
    }

    private void save() {
        List<String> ranking = ranking();
        ranking.add(score + ";" + (name.length() == 0 ? "Jogador" : name.toString()));
        ranking.sort((a, b) -> points(b) - points(a));
        while (ranking.size() > 5) ranking.remove(ranking.size() - 1);
        store.edit().putString("ranking", String.join("\n", ranking)).apply();
        state = State.END;
        layout();
    }

    private Button add(String id, String text, float x, float y, float w, float h, int color) {
        Button b = new Button();
        b.id = id;
        b.text = text;
        b.box = new RectF(x, y, x + w, y + h);
        b.color = color;
        buttons.add(b);
        return b;
    }

    private void layout() {
        buttons.clear();
        hover = -1;
        dirty = true;
        if (state == State.START || state == State.END) {
            add("play", state == State.START ? "Começar" : "Jogar de novo", 518, 1090, 500, 130, Menu.GREEN);
        } else if (state == State.NAME) {
            String keys = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
            for (int i = 0; i < keys.length(); i++) {
                String k = keys.substring(i, i + 1);
                add("k" + k, k, 96 + (i % 7) * 194, 440 + (i / 7) * 150, 180, 136, Menu.DARK);
            }
            add("space", "Espaço", 96 + 5 * 194, 440 + 3 * 150, 374, 136, Menu.DARK);
            add("del", "Apagar", 318, 1070, 420, 140, Menu.RED);
            add("ok", "Salvar", 798, 1070, 420, 140, Menu.GREEN);
        } else {
            String correct = BANK[order.get(number)][1];
            for (int i = 0; i < 4; i++) {
                int color = Menu.DARK;
                if (state == State.ANSWERED) {
                    if (options.get(i).equals(correct)) color = Menu.GREEN;
                    else if (i == chosen) color = Menu.RED;
                }
                add("o" + i, options.get(i), 64 + (i % 2) * 720, 660 + (i / 2) * 260, 688, 220, color);
            }
        }
    }

    private void press(String id) {
        if (id.equals("play")) newRound();
        else if (id.startsWith("o") && state == State.QUESTION) answer(id.charAt(1) - '0');
        else if (id.startsWith("k")) {
            if (name.length() < 12) name.append(id.charAt(1));
            sound(ToneGenerator.TONE_PROP_BEEP);
            dirty = true;
        } else if (id.equals("space")) {
            if (name.length() > 0 && name.length() < 12) name.append(' ');
            dirty = true;
        } else if (id.equals("del")) {
            if (name.length() > 0) name.setLength(name.length() - 1);
            dirty = true;
        } else if (id.equals("ok")) save();
    }

    private int hit(float[] f) {
        if (f[1] <= 0) return -1;
        float t = Menu.DIST / f[1];
        float x = (f[0] * t / Menu.PANEL_W + 0.5f) * Menu.WIDTH;
        float y = (0.5f - (f[2] * t - Menu.PANEL_Z) / Menu.PANEL_H) * Menu.HEIGHT;
        for (int i = 0; i < buttons.size(); i++) if (buttons.get(i).box.contains(x, y)) return i;
        return -1;
    }

    /** Atualiza o jogo. Devolve o painel quando precisa redesenhar, senão null. */
    Bitmap update(float[] forward) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0 : Math.min(0.05f, (now - last) * 1e-9f);
        last = now;
        int h = hit(forward);
        if (h != hover) {
            hover = h;
            dirty = true;
        }
        if (trigger) {
            trigger = false;
            if (hover >= 0) press(buttons.get(hover).id);
        }
        if (state == State.QUESTION) {
            left -= dt;
            if (left <= 0) answer(-1);
            else if ((int) Math.ceil(left) != shownSecond) dirty = true;
        } else if (state == State.ANSWERED) {
            pause -= dt;
            if (pause <= 0) {
                if (++number >= ROUND) finish();
                else ask();
            }
        }
        if (!dirty) return null;
        dirty = false;
        return draw();
    }

    private void text(Canvas c, String s, float y, float size, int color) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size);
        p.setColor(color);
        StaticLayout layout = StaticLayout.Builder.obtain(s, 0, s.length(), p, Menu.WIDTH - 200)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).build();
        c.save();
        c.translate(100, y);
        layout.draw(c);
        c.restore();
    }

    private Bitmap draw() {
        Bitmap b = Bitmap.createBitmap(Menu.WIDTH, Menu.HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xE0131428);
        c.drawRoundRect(new RectF(0, 0, Menu.WIDTH, Menu.HEIGHT), 48, 48, p);
        if (state == State.START) {
            text(c, "Jogo de perguntas", 100, 110, Color.WHITE);
            text(c, "10 perguntas, 20 segundos cada. Olhe a resposta e toque.", 280, 52, 0xFF8FD8E0);
            drawRanking(c, 480);
        } else if (state == State.END) {
            text(c, score + " pontos", 90, 130, Color.WHITE);
            text(c, "Você acertou " + right + " de " + ROUND, 270, 60, 0xFFFFC060);
            drawRanking(c, 430);
        } else if (state == State.NAME) {
            text(c, score + " pontos! Digite seu nome", 60, 70, Color.WHITE);
            p.setColor(0xFF262A4A);
            c.drawRoundRect(new RectF(268, 220, 1268, 380), 30, 30, p);
            text(c, name + "_", 245, 88, 0xFFFFC060);
        } else {
            shownSecond = (int) Math.ceil(left);
            text(c, "Pergunta " + (number + 1) + " de " + ROUND + "   |   " + score + " pontos", 50, 46, 0xFF8FD8E0);
            text(c, BANK[order.get(number)][0], 180, 80, Color.WHITE);
            p.setColor(0xFF2A2F52);
            c.drawRoundRect(new RectF(268, 560, 1268, 592), 16, 16, p);
            p.setColor(left > 5 ? 0xFFFFC060 : 0xFFE0283C);
            c.drawRoundRect(new RectF(268, 560, 268 + 1000 * Math.max(0, left) / SECONDS, 592), 16, 16, p);
        }
        for (int i = 0; i < buttons.size(); i++) {
            Button button = buttons.get(i);
            RectF box = new RectF(button.box);
            if (i == hover) box.inset(-8, -8);
            p.setColor(button.color == Menu.DARK ? 0xFF2E3560 : button.color);
            c.drawRoundRect(box, 22, 22, p);
            if (i == hover) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(10);
                p.setColor(Color.WHITE);
                c.drawRoundRect(box, 22, 22, p);
                p.setStyle(Paint.Style.FILL);
            }
            p.setColor(Color.WHITE);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(state == State.NAME ? 68 : 60);
            while (p.measureText(button.text) > box.width() - 30) p.setTextSize(p.getTextSize() - 2);
            c.drawText(button.text, box.centerX(), box.centerY() + p.getTextSize() * 0.35f, p);
        }
        return b;
    }

    private void drawRanking(Canvas c, float y) {
        List<String> ranking = ranking();
        text(c, "Ranking", y, 62, Color.WHITE);
        if (ranking.isEmpty()) text(c, "Ninguém jogou ainda", y + 110, 50, 0xFFB8C0D0);
        for (int i = 0; i < ranking.size(); i++) {
            String line = ranking.get(i);
            text(c, (i + 1) + ".  " + line.substring(line.indexOf(';') + 1) + "   " + points(line),
                    y + 105 + i * 82, 54, i == 0 ? 0xFFFFC060 : 0xFFD0D6E8);
        }
    }
}
