package br.leo.opengearvr;

import android.app.Activity;
import android.app.Presentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Navegador: um WebView numa tela virtual cujo conteúdo vira textura no VR. O olhar é o
 * cursor; toque clica, deslizar rola. Barra de botões e teclado são painéis próprios.
 * A WebView só é usada na thread principal; o desenho dos painéis, na thread do OpenGL.
 */
final class Browser {
    static final int WIDTH = 1280, HEIGHT = 800;
    // Tela e painel (metros): distância, centro na altura, largura e altura.
    static final float SCREEN_Y = 2.6f, SCREEN_Z = 0.4f, SCREEN_W = 3.8f, SCREEN_H = 2.375f;
    static final float PANEL_Y = 2.4f;

    /** x, y, z do centro e largura do painel inferior; e sua altura. */
    final float[] panel = new float[4];
    volatile float panelHeight;
    /** Posição do cursor na página (0..1), ou negativo quando o olhar está fora. */
    final float[] cursor = {-1, -1};

    private static final class Key {
        RectF box;
        String id, text;
    }

    private final Activity activity;
    private VirtualDisplay display;
    private Presentation window;
    private WebView web;
    private FrameLayout root;
    private View fullscreen;
    private WebChromeClient.CustomViewCallback fullscreenDone;

    private final List<Key> keys = new ArrayList<>();
    private final StringBuilder text = new StringBuilder();
    private boolean keyboard, address, numbers, dirty;
    private int hover = -1;
    private String title = "Início";
    private long downTime;
    private float dragX, dragY;
    private boolean dragging;

    private static final String HOME_PAGE =
            "<!doctype html><html lang=pt-BR><meta charset=utf-8><meta name=viewport content='width=device-width'>"
            + "<style>body{margin:0;background:#12162a;color:#fff;font-family:sans-serif;text-align:center}"
            + "h1{font-weight:300;letter-spacing:4px;margin:36px 0}a{display:inline-block;width:220px;margin:12px;"
            + "padding:48px 0;border-radius:18px;color:#fff;font-size:28px;text-decoration:none}</style>"
            + "<h1>VRApp Web</h1>"
            + "<a style=background:#2a62d6 href='https://www.google.com'>Google</a>"
            + "<a style=background:#c4221f href='https://m.youtube.com'>YouTube</a>"
            + "<a style=background:#3a3f55 href='https://pt.m.wikipedia.org'>Wikipédia</a><br>"
            + "<a style=background:#b4231c href='https://g1.globo.com'>g1</a>"
            + "<a style=background:#1f8f63 href='https://duckduckgo.com'>DuckDuckGo</a>"
            + "<a style=background:#8e2c9e href='https://leonardobiasoli.com.br'>Portfólio</a></html>";

    Browser(Activity activity) {
        this.activity = activity;
    }

    boolean isOpen() {
        return web != null;
    }

    void open(Surface surface) {
        close();
        DisplayManager manager = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
        display = manager.createVirtualDisplay("vrweb", WIDTH, HEIGHT, 240, surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION);
        window = new Presentation(activity, display.getDisplay());
        // sem foco: os controles do headset continuam na janela do VR e o teclado do Android não abre
        window.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        root = new FrameLayout(window.getContext());
        web = new WebView(window.getContext());
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String scheme = request.getUrl().getScheme();
                // links que abririam outros aplicativos são ignorados
                return !"http".equals(scheme) && !"https".equals(scheme);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                synchronized (Browser.this) {
                    String host = Uri.parse(url).getHost();
                    title = url.startsWith("http") && host != null && !host.equals("vrapp.local") ? host : "Início";
                    dirty = true;
                }
                Log.i("OpenGearVR", "pagina carregada");
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                fullscreen = view;
                fullscreenDone = callback;
                root.addView(view, new FrameLayout.LayoutParams(-1, -1));
            }

            @Override
            public void onHideCustomView() {
                if (fullscreen == null) return;
                root.removeView(fullscreen);
                fullscreen = null;
                fullscreenDone = null;
            }
        });
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        window.setContentView(root);
        window.show();
        synchronized (this) {
            keyboard = false;
            text.setLength(0);
            layout();
        }
        home();
    }

    void close() {
        if (web != null) {
            root.removeAllViews();
            web.destroy();
            web = null;
        }
        fullscreen = null;
        if (window != null) window.dismiss();
        window = null;
        if (display != null) display.release();
        display = null;
    }

    void pause() {
        if (web != null) web.onPause();
    }

    void resume() {
        if (web != null) web.onResume();
    }

    private void home() {
        web.loadDataWithBaseURL("https://vrapp.local/", HOME_PAGE, "text/html", "utf-8", null);
        synchronized (this) {
            title = "Início";
            dirty = true;
        }
    }

    /** Endereço completo abre direto; o resto vira busca. */
    private void go(String typed) {
        String value = typed.trim();
        if (value.isEmpty()) return;
        boolean isAddress = !value.contains(" ") && value.contains(".");
        String url = value.startsWith("http") ? value
                : isAddress ? "https://" + value.toLowerCase()
                : "https://www.google.com/search?q=" + Uri.encode(value);
        web.loadUrl(url);
    }

    // ---------- Controles ----------

    private void touch(int action, float x, float y) {
        if (web == null) return;
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) downTime = now;
        MotionEvent e = MotionEvent.obtain(downTime, now, action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        root.dispatchTouchEvent(e);
        e.recycle();
    }

    void tap() {
        String id = null;
        synchronized (this) {
            if (hover >= 0 && hover < keys.size()) id = keys.get(hover).id;
        }
        if (id != null) {
            press(id);
        } else if (cursor[0] >= 0 && web != null) {
            float x = cursor[0] * WIDTH, y = cursor[1] * HEIGHT;
            touch(MotionEvent.ACTION_DOWN, x, y);
            root.postDelayed(() -> touch(MotionEvent.ACTION_UP, x, y), 60);
        }
    }

    /** Deslizar no touchpad arrasta a página (rola), a partir do ponto olhado. */
    void drag(float dx, float dy) {
        if (web == null) return;
        if (!dragging) {
            if (Math.hypot(dx, dy) < 30) return;
            dragging = true;
            dragX = cursor[0] >= 0 ? cursor[0] * WIDTH : WIDTH / 2f;
            dragY = cursor[1] >= 0 ? cursor[1] * HEIGHT : HEIGHT / 2f;
            touch(MotionEvent.ACTION_DOWN, dragX, dragY);
        }
        // cima/baixo no touchpad rola na vertical; frente/trás, na horizontal
        touch(MotionEvent.ACTION_MOVE, dragX - dx * 1.2f, dragY + dy * 1.6f);
    }

    /** Fim do deslizar. Devolve true se havia rolagem (não conta como toque). */
    boolean release(float dx, float dy) {
        if (!dragging) return false;
        dragging = false;
        touch(MotionEvent.ACTION_UP, dragX - dx * 1.2f, dragY + dy * 1.6f);
        return true;
    }

    /** Botão voltar: fecha teclado, sai da tela cheia ou volta a página. False = sair. */
    boolean back() {
        synchronized (this) {
            if (keyboard) {
                keyboard = false;
                layout();
                return true;
            }
        }
        if (fullscreen != null) {
            fullscreenDone.onCustomViewHidden();
            return true;
        }
        if (web != null && web.canGoBack()) {
            web.goBack();
            return true;
        }
        return false;
    }

    private void press(String id) {
        if (web == null) return;
        String submit = null;
        boolean toAddress = false;
        synchronized (this) {
            if (id.equals("endereco") || id.equals("digitar")) {
                keyboard = true;
                address = id.equals("endereco");
                text.setLength(0);
            } else if (id.equals("fechar")) {
                keyboard = false;
            } else if (id.equals("numeros")) {
                numbers = !numbers;
            } else if (id.equals("apagar")) {
                if (text.length() > 0) text.setLength(text.length() - 1);
            } else if (id.equals("espaco")) {
                text.append(' ');
            } else if (id.startsWith("t:")) {
                if (text.length() < 200) text.append(id.substring(2));
            } else if (id.equals("ir")) {
                keyboard = false;
                submit = text.toString();
                toAddress = address;
            }
            layout();
        }
        if (id.equals("pagina_voltar") && web.canGoBack()) web.goBack();
        else if (id.equals("avancar") && web.canGoForward()) web.goForward();
        else if (id.equals("recarregar")) web.reload();
        else if (id.equals("inicio")) home();
        if (submit == null) return;
        if (toAddress) go(submit);
        else typeInPage(submit);
    }

    // Escreve no campo que está selecionado na página e envia.
    private void typeInPage(String value) {
        web.evaluateJavascript("(function(t){var e=document.activeElement;if(!e)return;"
                + "if('value' in e){var d=Object.getOwnPropertyDescriptor(Object.getPrototypeOf(e),'value');"
                + "if(d&&d.set)d.set.call(e,t);else e.value=t;"
                + "e.dispatchEvent(new Event('input',{bubbles:true}));"
                + "e.dispatchEvent(new Event('change',{bubbles:true}));"
                + "e.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',keyCode:13,bubbles:true}));"
                + "if(e.form){e.form.requestSubmit?e.form.requestSubmit():e.form.submit();}}"
                + "else if(e.isContentEditable){e.textContent=t;}})(" + JSONObject.quote(value) + ")", null);
    }

    /** Abre o teclado direto (capturas de teste). */
    synchronized void previewKeyboard() {
        keyboard = true;
        address = true;
        text.setLength(0);
        text.append("wikipedia.org");
        layout();
    }

    // ---------- Painéis ----------

    private void key(String id, String label, float x, float y, float w, float h) {
        Key k = new Key();
        k.id = id;
        k.text = label;
        k.box = new RectF(x, y, x + w, y + h);
        keys.add(k);
    }

    private void layout() {
        keys.clear();
        hover = -1;
        dirty = true;
        if (!keyboard) {
            key("pagina_voltar", "◀", 16, 24, 120, 112);
            key("avancar", "▶", 148, 24, 120, 112);
            key("recarregar", "⟳", 280, 24, 120, 112);
            key("inicio", "Início", 412, 24, 160, 112);
            key("endereco", "Buscar ou endereço", 584, 24, 450, 112);
            key("digitar", "Digitar", 1046, 24, 218, 112);
            return;
        }
        String[] rows = numbers ? new String[]{"1234567890", "-_/:@&=?#%", ".,;!()+*'\""}
                : new String[]{"qwertyuiop", "asdfghjkl", "zxcvbnm.-"};
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            float x = (1280 - row.length() * 124) / 2f;
            for (int i = 0; i < row.length(); i++) {
                String c = row.substring(i, i + 1);
                key("t:" + c, c, x + i * 124, 140 + r * 122, 116, 112);
            }
        }
        key("numeros", numbers ? "ABC" : "123", 20, 510, 180, 112);
        key("espaco", "Espaço", 212, 510, 400, 112);
        key("t:.com", ".com", 624, 510, 160, 112);
        key("apagar", "Apagar", 796, 510, 180, 112);
        key("fechar", "Fechar", 988, 510, 130, 112);
        key("ir", "Ir", 1130, 510, 130, 112);
    }

    /** Calcula o olhar e redesenha o painel quando preciso (thread do OpenGL). */
    synchronized Bitmap update(float[] f) {
        int height = keyboard ? 640 : 160;
        panel[0] = 0;
        panel[1] = PANEL_Y;
        panel[3] = keyboard ? 2.7f : 3.0f;
        panelHeight = panel[3] * height / 1280f;
        panel[2] = keyboard ? -0.75f : -1.0f;

        int over = -1;
        cursor[0] = cursor[1] = -1;
        if (f[1] > 0) {
            float t = PANEL_Y / f[1];
            float u = f[0] * t / panel[3] + 0.5f, v = 0.5f - (f[2] * t - panel[2]) / panelHeight;
            if (u >= 0 && u <= 1 && v >= 0 && v <= 1) {
                for (int i = 0; i < keys.size(); i++) {
                    if (keys.get(i).box.contains(u * 1280, v * height)) over = i;
                }
            } else {
                t = SCREEN_Y / f[1];
                u = f[0] * t / SCREEN_W + 0.5f;
                v = 0.5f - (f[2] * t - SCREEN_Z) / SCREEN_H;
                if (u >= 0 && u <= 1 && v >= 0 && v <= 1) {
                    cursor[0] = u;
                    cursor[1] = v;
                }
            }
        }
        if (over != hover) {
            hover = over;
            dirty = true;
        }
        if (!dirty) return null;
        dirty = false;
        return draw(height);
    }

    private Bitmap draw(int height) {
        Bitmap b = Bitmap.createBitmap(1280, height, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xF0151A2E);
        c.drawRoundRect(new RectF(0, 0, 1280, height), 30, 30, p);
        p.setTextAlign(Paint.Align.CENTER);
        if (keyboard) {
            p.setColor(0xFF262C48);
            c.drawRoundRect(new RectF(20, 16, 1260, 122), 18, 18, p);
            p.setTextSize(56);
            p.setColor(0xFFFFC060);
            String shown = text.length() > 42 ? "…" + text.substring(text.length() - 42) : text.toString();
            c.drawText(shown + "_", 640, 90, p);
        }
        for (int i = 0; i < keys.size(); i++) {
            Key k = keys.get(i);
            p.setColor(i == hover ? 0xFF2F9E6A : 0xFF2E3560);
            c.drawRoundRect(k.box, 16, 16, p);
            p.setColor(Color.WHITE);
            String label = k.id.equals("endereco") && !title.equals("Início") ? title : k.text;
            p.setTextSize(52);
            while (p.measureText(label) > k.box.width() - 16 && p.getTextSize() > 24) {
                p.setTextSize(p.getTextSize() - 2);
            }
            c.drawText(label, k.box.centerX(), k.box.centerY() + p.getTextSize() * 0.35f, p);
        }
        return b;
    }
}
