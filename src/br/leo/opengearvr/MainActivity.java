package br.leo.opengearvr;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.media.ToneGenerator;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class MainActivity extends Activity implements SensorEventListener, GLSurfaceView.Renderer {
    private static final String TAG = "OpenGearVR";
    // Tempo entre ler o sensor e a imagem aparecer na tela (segundos).
    private static final float PREDICT = 0.050f;
    private static final long HOLD_MS = 5000;
    private static final String[] ROOMS = {"Sala de cinema", "Home theater 300 pol.", "Cinema ao ar livre"};

    private GLSurfaceView view;
    private SensorManager sensors;
    private HandlerThread sensorThread;
    private final Handler handler = new Handler(Looper.getMainLooper());

    // Rastreamento
    private final float[] rotation = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    private final float[] gyro = new float[3];
    private boolean started;
    private long lastGyro;
    private volatile float yawOffset = 0;
    private volatile boolean recenter = true;
    private volatile boolean snap;          // copiar o próximo vetor de rotação de uma vez
    private int offSamples;
    private final Runnable align = this::align;
    private volatile boolean fixedView;     // vista presa à frente, para capturas de teste

    // Estado (lido pela thread de desenho)
    private final Menu menu = new Menu();
    private volatile int mode = Shaders.HOME;
    private volatile int hover = -1;
    private volatile boolean menuDirty = true;
    private volatile float zoom = 1f;
    private volatile boolean confirmExit;
    private volatile boolean worn = true;
    private volatile long backSince;
    private volatile float volumeLevel;
    private volatile long volumeUntil;
    private volatile Bitmap pendingPhoto;
    private int room = 0;
    private Runnable parent;      // para onde o botão voltar leva
    private boolean resumed;

    // Controles
    private float padX, padY;
    // Pergunta "trazer o launcher para cá?" quando o olhar fica longe dele.
    private static final long AWAY_NANOS = 5_000_000_000L;
    private volatile boolean askAdjust, adjustRefused;
    private long awaySince;
    private volatile float panelTilt;      // inclinação do launcher (radianos)
    private volatile long splashStart;     // 0 = abertura ainda não apareceu
    private int splashTex;
    private final Coaster coaster = new Coaster();
    private final Solar solar = new Solar();
    private final Targets targets = new Targets();
    private final Quiz quiz = new Quiz();
    private final Island island = new Island();
    private PcMonitor pc;
    private SurfaceTexture pcTexture;
    private Surface pcSurface;
    private volatile boolean pcFrame;
    private int pcTex;
    private final float[] pcMatrix = new float[16];
    private final Passthrough passthrough = new Passthrough(this);
    private SurfaceTexture cameraTexture;
    private volatile boolean cameraFrame, arMenu;
    private int cameraTex;
    private final float[] cameraMatrix = new float[16];
    private final Browser browser = new Browser(this);
    private SurfaceTexture webTexture;
    private Surface webSurface;
    private boolean webWaiting;              // navegador pedido antes de a superfície existir
    private volatile boolean webFrame;
    private int webTex;
    private final float[] webMatrix = new float[16];
    private boolean padDown, zooming;
    private ToneGenerator tone;

    // Vídeo
    private MediaPlayer player;
    private Surface movieSurface;
    private SurfaceTexture movieTexture;
    private File waiting;          // vídeo pedido antes de a superfície existir
    private volatile boolean frameAvailable;
    private volatile float movieAspect;

    // OpenGL
    private final int[] programs = new int[Shaders.COUNT];
    private int menuTex, dialogTex, photoTex, movieTex;
    private int width, height;
    private FloatBuffer quad;
    private final float[] movieMatrix = new float[16];
    private final long start = System.nanoTime();
    private int frames;
    private long fpsStart;

    private final Runnable takeOff = () -> setWorn(false);
    private final Runnable askExit = () -> {
        backSince = 0;
        confirmExit = true;
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = 1f;
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(lp);
        sensors = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        view = new GLSurfaceView(this);
        view.setEGLContextClientVersion(2);
        view.setPreserveEGLContextOnPause(true);
        view.setRenderer(this);
        view.setFocusable(true);
        view.setFocusableInTouchMode(true);
        view.setOnCapturedPointerListener((v, e) -> onPad(e));
        setContentView(view);
        pc = new PcMonitor(getPreferences(MODE_PRIVATE));
        menu.dock[0] = this::showHome;
        menu.dock[1] = this::showLibrary;
        menu.dock[2] = this::showBrowser;
        menu.dock[3] = this::showSettings;
        mode = Shaders.SPLASH;
        registerReceiver(detach, new IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED));
        onNewIntent(getIntent());
        if (checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
        }
    }

    // Aberto pelo encaixe no headset: começa escuro até o sensor de rosto avisar.
    // "tela" no intent abre uma tela direto (usado para testes pelo adb).
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())) {
            Log.i(TAG, "encaixado no headset");
            setWorn(false);
        }
        fixedView = intent.getBooleanExtra("fixo", false);
        String screen = intent.getStringExtra("tela");
        if (screen == null) return;
        if (screen.equals("home")) showHome();
        else if (screen.equals("biblioteca")) showLibrary();
        else if (screen.equals("montanha")) rideCoaster();
        else if (screen.equals("solar")) showSolar();
        else if (screen.equals("alvo")) showTargets();
        else if (screen.equals("quiz")) showQuiz();
        else if (screen.equals("ilha")) showIsland();
        else if (screen.equals("web")) showBrowser();
        else if (screen.equals("ar")) showAr();
        else if (screen.equals("monitor")) showMonitor();
        else if (screen.equals("webteclado")) {
            showBrowser();
            view.postDelayed(browser::previewKeyboard, 1500);
        }
        else if (screen.equals("ilhajogar")) {
            showIsland();
            island.tap();
        }
        else if (screen.equals("pergunta") || screen.equals("teclado")) {
            showQuiz();
            quiz.preview(screen.equals("teclado"));
        }
        else if (screen.equals("jogar")) {
            showTargets();
            targets.shoot();
        }
        else if (screen.equals("saturno")) {
            showSolar();
            solar.visit(6);
        }
        else if (screen.startsWith("sala")) {
            room = Math.max(0, Math.min(2, screen.charAt(screen.length() - 1) - '0'));
            List<File> files = find(false, ".mp4", ".mkv", ".webm", ".mov");
            showMovies();
            watch(files.isEmpty() ? null : files.get(0));
        }
    }

    private final BroadcastReceiver detach = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            UsbDevice d = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
            if (d != null && d.getVendorId() == 0x04e8 && d.getProductId() == 0xa500) {
                Log.i(TAG, "retirado do headset");
                finishAndRemoveTask();
            }
        }
    };

    @Override
    protected void onDestroy() {
        unregisterReceiver(detach);
        browser.close();
        passthrough.close();
        pc.stop();
        stopVideo();
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (!focus) return;
        view.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        view.requestFocus();
        view.requestPointerCapture();
    }

    @Override
    protected void onResume() {
        super.onResume();
        view.onResume();
        resumed = true;
        if (worn) browser.resume();
        openCamera();
        connectPc();
        if (worn) startSensors();
    }

    @Override
    protected void onPause() {
        resumed = false;
        stopSensors();
        if (player != null && player.isPlaying()) player.pause();
        browser.pause();
        passthrough.close();
        pc.stop();
        view.onPause();
        super.onPause();
    }

    // ---------- Telas ----------

    private void open(int newMode, Runnable back) {
        if (newMode != Shaders.BROWSER && browser.isOpen()) browser.close();
        if (newMode != Shaders.AR) passthrough.close();
        if (newMode != Shaders.MONITOR && pc != null) pc.stop();
        // O launcher sempre surge na direção para onde o usuário está olhando.
        if (newMode == Shaders.HOME && mode != Shaders.HOME) recenter = true;
        askAdjust = false;
        mode = newMode;
        parent = back;
        zoom = 1f;
        hover = -1;
        menuDirty = true;
    }

    private static final String[] VIDEO = {".mp4", ".mkv", ".webm", ".mov"};
    private static final String[] PHOTO = {".jpg", ".jpeg", ".png"};

    private void showHome() {
        stopVideo();
        synchronized (menu) {
            menu.clear("Em destaque", 0);
            menu.add("Sala de cinema", Menu.RED, () -> showMovies(0));
            menu.add("Home theater 300\"", Menu.PURPLE, () -> showMovies(1));
            menu.add("Cinema ao ar livre", Menu.GREEN, () -> showMovies(2));
            menu.add("Fotos e vídeos 360°", Menu.ORANGE, this::show360);
            menu.add("Montanha-russa", Menu.RED, this::rideCoaster);
            menu.add("Sistema solar", Menu.PURPLE, this::showSolar);
            menu.add("Tiro ao alvo", Menu.ORANGE, this::showTargets);
            menu.add("Perguntas", Menu.BLUE, this::showQuiz);
            menu.add("Ilha das moedas", Menu.GREEN, this::showIsland);
            menu.add("Realidade aumentada", Menu.BLUE, this::showAr);
            menu.add("Monitor do PC", Menu.PURPLE, this::showMonitor);
        }
        open(Shaders.HOME, null);
    }

    // Tudo o que há no celular: filmes, vídeos e fotos 360°.
    private void showLibrary() {
        stopVideo();
        synchronized (menu) {
            menu.clear("Biblioteca", 1);
            for (File f : find(false, VIDEO)) menu.add(f.getName(), Menu.PURPLE, () -> {
                watch(f);
                parent = this::showLibrary;
            });
            for (File f : find(true, VIDEO)) menu.add(f.getName(), Menu.ORANGE, () -> view360(f, true, this::showLibrary));
            for (File f : find(true, PHOTO)) menu.add(f.getName(), Menu.BLUE, () -> view360(f, false, this::showLibrary));
        }
        open(Shaders.HOME, this::showHome);
    }

    private void showSettings() {
        stopVideo();
        synchronized (menu) {
            menu.clear("Ajustes", 3);
            menu.add("Recentralizar", Menu.DARK, this::align);
            menu.add("Sair do VRApp", Menu.DARK, () -> confirmExit = true);
        }
        open(Shaders.HOME, this::showHome);
    }

    private void showBrowser() {
        stopVideo();
        open(Shaders.BROWSER, this::showHome);
        align();
        if (webSurface == null) webWaiting = true;
        else browser.open(webSurface);
    }

    private void showMonitor() {
        stopVideo();
        open(Shaders.MONITOR, this::showHome);
        align();
        connectPc();
    }

    private void connectPc() {
        if (mode == Shaders.MONITOR && pcSurface != null && resumed && worn && !pc.running()) pc.start(pcSurface);
    }

    private void showAr() {
        stopVideo();
        if (checkSelfPermission(android.Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, 2);
        }
        arMenu = false;
        open(Shaders.AR, this::showHome);
        align();
        openCamera();
    }

    private void openCamera() {
        if (mode == Shaders.AR && cameraTexture != null && resumed && worn) passthrough.open(cameraTexture);
    }

    // Menu flutuando sobre o mundo real.
    private void toggleArMenu() {
        arMenu = !arMenu;
        if (!arMenu) return;
        synchronized (menu) {
            menu.clear("Realidade aumentada", 0);
            menu.add("Trocar de câmera", Menu.BLUE, () -> {
                passthrough.next();
                openCamera();
            });
            menu.add("Ocultar menu", Menu.DARK, () -> arMenu = false);
            menu.add("Sair", Menu.RED, this::showHome);
        }
        hover = -1;
        menuDirty = true;
        recenter = true;
    }

    private void showIsland() {
        stopVideo();
        island.restart(getPreferences(MODE_PRIVATE));
        open(Shaders.ISLAND, this::showHome);
        align();
    }

    private void show360() {
        stopVideo();
        synchronized (menu) {
            menu.clear("Fotos e vídeos 360°", 0);
            for (File f : find(true, VIDEO)) menu.add(f.getName(), Menu.ORANGE, () -> view360(f, true, this::show360));
            for (File f : find(true, PHOTO)) menu.add(f.getName(), Menu.BLUE, () -> view360(f, false, this::show360));
        }
        open(Shaders.HOME, this::showHome);
    }

    private void showQuiz() {
        stopVideo();
        quiz.restart(getPreferences(MODE_PRIVATE));
        open(Shaders.QUIZ, this::showHome);
        align();
    }

    private void showTargets() {
        stopVideo();
        targets.restart(getPreferences(MODE_PRIVATE));
        open(Shaders.TARGET, this::showHome);
        align();
    }

    private void showSolar() {
        stopVideo();
        solar.restart();
        open(Shaders.SOLAR, this::showHome);
        align();
    }

    private void rideCoaster() {
        stopVideo();
        coaster.restart();
        open(Shaders.WORLD, this::showHome);
        align();
    }

    private void showMovies(int newRoom) {
        room = newRoom;
        showMovies();
    }

    private void showMovies() {
        stopVideo();
        List<File> files = find(false, VIDEO);
        synchronized (menu) {
            menu.clear(ROOMS[room], 0);
            for (File f : files) menu.add(f.getName(), Menu.PURPLE, () -> watch(f));
            menu.add(files.isEmpty() ? "Sem vídeos: ver a sala" : "Só ver a sala", Menu.DARK, () -> watch(null));
        }
        open(Shaders.HOME, this::showHome);
    }

    private void showMedia(boolean video) {
        stopVideo();
        List<File> files = find(true, video ? VIDEO : PHOTO);
        synchronized (menu) {
            menu.clear(video ? "Vídeos 360°" : "Fotos 360°", 0);
            for (File f : files) {
                menu.add(f.getName(), video ? Menu.ORANGE : Menu.BLUE,
                        () -> view360(f, video, () -> showMedia(video)));
            }
            if (files.isEmpty()) menu.add("Nada na pasta VR360", Menu.DARK, () -> {
            });
        }
        open(Shaders.HOME, this::showHome);
    }

    private void view360(File f, boolean video, Runnable back) {
        if (video) {
            play(f);
            open(Shaders.VIDEO360, back);
        } else {
            loadPhoto(f);
            open(Shaders.PHOTO, back);
        }
    }

    private void watch(File movie) {
        if (movie != null) play(movie);
        open(Shaders.CINEMA + room, this::showMovies);
    }

    // Arquivos 360 ficam em VR360 (ou têm "360" no nome); os demais vão para o cinema.
    private List<File> find(boolean wants360, String... extensions) {
        List<File> out = new ArrayList<>();
        File sd = Environment.getExternalStorageDirectory();
        for (String dir : new String[]{"VR360", "Movies", "Download", "Pictures", "DCIM/Camera"}) {
            File[] list = new File(sd, dir).listFiles();
            if (list == null) continue;
            Arrays.sort(list);
            for (File f : list) {
                String n = f.getName().toLowerCase(Locale.ROOT);
                boolean is360 = dir.equals("VR360") || n.contains("360");
                if (!f.isFile() || is360 != wants360) continue;
                for (String e : extensions) {
                    if (n.endsWith(e)) {
                        out.add(f);
                        break;
                    }
                }
            }
        }
        return out;
    }

    private void loadPhoto(File f) {
        new Thread(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            o.inSampleSize = 1;
            while (o.outWidth / o.inSampleSize > 4096) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            // ES 2.0 exige potência de dois para textura que repete na horizontal.
            if (b != null) pendingPhoto = Bitmap.createScaledBitmap(b, 4096, 2048, true);
        }).start();
    }

    // ---------- Vídeo ----------

    private void play(File f) {
        stopVideo();
        if (movieSurface == null) {
            waiting = f;
            return;
        }
        try {
            MediaPlayer p = new MediaPlayer();
            p.setDataSource(f.getPath());
            p.setSurface(movieSurface);
            p.setLooping(true);
            p.setOnVideoSizeChangedListener((mp, w, h) -> {
                if (h > 0) movieAspect = w / (float) h;
            });
            p.setOnPreparedListener(mp -> {
                if (worn && resumed) mp.start();
            });
            p.setOnErrorListener((mp, what, extra) -> {
                Log.e(TAG, "erro no video " + what + "/" + extra);
                return true;
            });
            p.prepareAsync();
            player = p;
            Log.i(TAG, "video " + f.getName());
        } catch (Exception e) {
            Log.e(TAG, "nao abriu " + f, e);
        }
    }

    private void stopVideo() {
        if (player != null) player.release();
        player = null;
        waiting = null;
        movieAspect = 0;
    }

    // ---------- Sensores ----------

    private void startSensors() {
        stopSensors();
        sensorThread = new HandlerThread("sensores", Process.THREAD_PRIORITY_URGENT_DISPLAY);
        sensorThread.start();
        Handler h = new Handler(sensorThread.getLooper());
        started = false;
        lastGyro = 0;
        sensors.registerListener(this, sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE_UNCALIBRATED),
                SensorManager.SENSOR_DELAY_FASTEST, 0, h);
        sensors.registerListener(this, sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR),
                SensorManager.SENSOR_DELAY_GAME, 0, h);
    }

    private void stopSensors() {
        sensors.unregisterListener(this);
        if (sensorThread != null) sensorThread.quitSafely();
        sensorThread = null;
    }

    // Integra o giroscópio bruto (reage na hora) e usa o vetor de rotação do Android
    // só para corrigir o desvio, devagar e quando a cabeça está quase parada.
    @Override
    public void onSensorChanged(SensorEvent e) {
        if (e.sensor.getType() == Sensor.TYPE_GYROSCOPE_UNCALIBRATED) {
            float wx = e.values[0] - e.values[3], wy = e.values[1] - e.values[4],
                    wz = e.values[2] - e.values[5];
            long dt = lastGyro == 0 ? 0 : e.timestamp - lastGyro;
            lastGyro = e.timestamp;
            synchronized (rotation) {
                gyro[0] = wx;
                gyro[1] = wy;
                gyro[2] = wz;
                if (started && dt > 0 && dt < 100_000_000L) {
                    float t = dt * 1e-9f;
                    System.arraycopy(rotate(rotation, wx * t, wy * t, wz * t), 0, rotation, 0, 9);
                }
            }
            return;
        }
        float[] m = new float[9];
        SensorManager.getRotationMatrixFromVector(m, e.values);
        synchronized (rotation) {
            if (!started || snap) {
                System.arraycopy(m, 0, rotation, 0, 9);
                started = true;
                snap = false;
                offSamples = 0;
                recenter = true;
                return;
            }
            if (Math.abs(gyro[0]) + Math.abs(gyro[1]) + Math.abs(gyro[2]) > 0.25f) return;
            // erro = R^T * referencia, convertido em vetor de rotação (ângulos pequenos)
            float[] r = rotation;
            float e21 = r[2] * m[1] + r[5] * m[4] + r[8] * m[7], e12 = r[1] * m[2] + r[4] * m[5] + r[7] * m[8];
            float e02 = r[0] * m[2] + r[3] * m[5] + r[6] * m[8], e20 = r[2] * m[0] + r[5] * m[3] + r[8] * m[6];
            float e10 = r[1] * m[0] + r[4] * m[3] + r[7] * m[6], e01 = r[0] * m[1] + r[3] * m[4] + r[6] * m[7];
            // Diferença grande (mais de 6 graus) por um instante: pula direto, sem deslizar.
            float trace = 0;
            for (int i = 0; i < 9; i++) trace += r[i] * m[i];
            offSamples = (trace - 1) / 2 < 0.9945f ? offSamples + 1 : 0;
            if (offSamples > 12) {
                System.arraycopy(m, 0, rotation, 0, 9);
                offSamples = 0;
                return;
            }
            float k = 0.5f * 0.02f;
            System.arraycopy(rotate(r, k * (e21 - e12), k * (e02 - e20), k * (e10 - e01)), 0, rotation, 0, 9);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    // ---------- Controles ----------

    // Endireita o horizonte e coloca a frente onde o usuário está olhando.
    private void align() {
        snap = true;
        recenter = true;
    }

    // Fora do rosto: tela preta, brilho mínimo, sensores e vídeo parados.
    private void setWorn(boolean on) {
        if (on == worn) return;
        worn = on;
        Log.i(TAG, on ? "headset colocado" : "headset retirado");
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = on ? 1f : 0f;
        getWindow().setAttributes(lp);
        if (on) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (resumed) startSensors();
            openCamera();
            connectPc();
            // Espera o headset assentar no rosto e alinha de novo.
            handler.postDelayed(align, 900);
            if (player != null) player.start();
            browser.resume();
            view.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            handler.removeCallbacks(align);
            stopSensors();
            if (player != null && player.isPlaying()) player.pause();
            browser.pause();
            passthrough.close();
            pc.stop();
            confirmExit = false;
            view.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
            view.requestRender();
        }
    }

    // Os controles do headset chegam como mouse: touchpad = botão primário + movimento,
    // voltar = botão secundário, volume = roda, sensor de rosto = salto de 127.
    private boolean onPad(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_MOVE && e.getButtonState() == 0
                && Math.abs(e.getX()) == 127 && e.getX() == e.getY()) {
            handler.removeCallbacks(takeOff);
            if (e.getX() < 0) setWorn(true);
            else handler.postDelayed(takeOff, 1500);       // ignora oscilação ao ajustar
            return true;
        }
        int extra = MotionEvent.BUTTON_FORWARD | MotionEvent.BUTTON_TERTIARY | MotionEvent.BUTTON_BACK;
        if ((e.getButtonState() & extra) != 0 || (e.getActionButton() & extra) != 0) {
            if (action == MotionEvent.ACTION_DOWN) home();
            Log.i(TAG, "botao extra " + e.getButtonState() + " acao " + action);
            return true;
        }
        if (action == MotionEvent.ACTION_SCROLL) {
            changeVolume(e.getAxisValue(MotionEvent.AXIS_VSCROLL) > 0);
        } else if (action == MotionEvent.ACTION_DOWN) {
            if ((e.getButtonState() & MotionEvent.BUTTON_SECONDARY) != 0) {
                backSince = System.currentTimeMillis();
                handler.postDelayed(askExit, HOLD_MS);
                return true;
            }
            setWorn(true);
            padDown = true;
            zooming = false;
            padX = padY = 0;
        } else if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
                && backSince != 0) {
            boolean click = action == MotionEvent.ACTION_UP
                    && System.currentTimeMillis() - backSince < 600;
            handler.removeCallbacks(askExit);
            backSince = 0;
            if (click) back();
        } else if (action == MotionEvent.ACTION_MOVE && padDown) {
            float dx = 0, dy = 0;
            for (int i = 0; i < e.getHistorySize(); i++) {
                dx += e.getHistoricalX(i);
                dy += e.getHistoricalY(i);
            }
            dx += e.getX();
            dy += e.getY();
            padX += dx;
            padY += dy;
            if (mode == Shaders.ISLAND && Math.hypot(padX, padY) > 25) island.drag(padX, padY);
            if (mode == Shaders.BROWSER && !confirmExit) browser.drag(padX, padY);
            if (mode != Shaders.HOME && mode != Shaders.TARGET && mode != Shaders.QUIZ && mode != Shaders.ISLAND && mode != Shaders.BROWSER && mode != Shaders.AR && !zooming && Math.abs(padY) > 40
                    && Math.abs(padY) > 1.5f * Math.abs(padX)) {
                zooming = true;
                dy = padY;
            }
            if (zooming && !confirmExit) zoom = Math.max(0.7f, Math.min(1.8f, zoom - dy * 0.0015f));
        } else if (action == MotionEvent.ACTION_UP && padDown) {
            padDown = false;
            island.release();
            if (mode == Shaders.BROWSER && browser.release(padX, padY)) return true;
            boolean tap = Math.abs(padX) < 80 && Math.abs(padY) < 80;
            if (confirmExit) {
                if (tap) finish();
            } else if (!zooming) {
                if (tap) tap();
                else swipe(padX, padY);
            }
        }
        return true;
    }

    private void tap() {
        if (askAdjust) {
            askAdjust = false;
            recenter = true;
            return;
        }
        if (mode == Shaders.SPLASH) {
            showHome();
        } else if (mode == Shaders.HOME) {
            Runnable action = null;
            synchronized (menu) {
                action = menu.action(hover);
            }
            if (action != null) action.run();
        } else if (mode == Shaders.MONITOR) {
            if (!pc.running()) {
                pc.forget();
                connectPc();
            } else {
                align();
            }
        } else if (mode == Shaders.AR) {
            Runnable action = null;
            synchronized (menu) {
                if (arMenu && hover >= 0) action = menu.action(hover);
            }
            if (action != null) action.run();
            else toggleArMenu();
        } else if (mode == Shaders.BROWSER) {
            browser.tap();
        } else if (mode == Shaders.ISLAND) {
            island.tap();
        } else if (mode == Shaders.QUIZ) {
            quiz.select();
        } else if (mode == Shaders.TARGET) {
            targets.shoot();
        } else if (mode == Shaders.SOLAR) {
            solar.tap();
        } else if (mode == Shaders.WORLD) {
            coaster.togglePause();
        } else if (player != null) {
            if (player.isPlaying()) player.pause();
            else player.start();
        } else {
            align();
        }
    }

    private void swipe(float dx, float dy) {
        if (mode == Shaders.HOME) {
            synchronized (menu) {
                menu.turnPage(Math.abs(dx) > Math.abs(dy) ? (dx < 0 ? 1 : -1) : (dy < 0 ? 1 : -1));
            }
            menuDirty = true;
        } else if (mode == Shaders.SOLAR && Math.abs(dx) > Math.abs(dy)) {
            solar.faster(dx < 0 ? 1 : -1);           // frente acelera o tempo, trás desacelera
        } else if (player != null && Math.abs(dx) > Math.abs(dy)) {
            int step = dx < 0 ? 10000 : -10000;          // frente avança, trás volta
            player.seekTo(Math.max(0, player.getCurrentPosition() + step));
        }
    }

    private void home() {
        confirmExit = false;
        showHome();
        align();
    }

    private void back() {
        if (confirmExit) {
            confirmExit = false;
        } else if (askAdjust) {
            askAdjust = false;
            adjustRefused = true;          // só pergunta de novo depois de olhar para o launcher
        } else if (mode == Shaders.AR && arMenu) {
            arMenu = false;
        } else if (mode == Shaders.BROWSER && browser.back()) {
            return;
        } else if (mode == Shaders.SOLAR && solar.back()) {
            return;
        } else if (parent != null) {
            parent.run();
        } else {
            align();
        }
    }

    private void changeVolume(boolean up) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                up ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
        volumeLevel = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                / (float) am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        volumeUntil = System.currentTimeMillis() + 2000;
        if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 80);
        tone.startTone(ToneGenerator.TONE_PROP_BEEP, 80);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        Log.i(TAG, "tecla " + KeyEvent.keyCodeToString(k) + " acao " + e.getAction());
        if ((k == KeyEvent.KEYCODE_FORWARD || k == KeyEvent.KEYCODE_HOME || k == KeyEvent.KEYCODE_MENU)
                && e.getAction() == KeyEvent.ACTION_UP) {
            home();
            return true;
        }
        if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN) {
            return super.dispatchKeyEvent(e);
        }
        return true;   // o voltar do sistema é ignorado: sair só pela pergunta
    }

    // ---------- Desenho ----------

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) Log.e(TAG, "shader: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }

    private static int texture(int target) {
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        GLES20.glBindTexture(target, t[0]);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        return t[0];
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        int vs = shader(GLES20.GL_VERTEX_SHADER, Shaders.VERTEX);
        for (int i = 0; i < Shaders.COUNT; i++) {
            programs[i] = GLES20.glCreateProgram();
            GLES20.glAttachShader(programs[i], vs);
            GLES20.glAttachShader(programs[i], shader(GLES20.GL_FRAGMENT_SHADER, Shaders.fragment(i)));
            GLES20.glBindAttribLocation(programs[i], 0, "p");
            GLES20.glLinkProgram(programs[i]);
            int[] ok = new int[1];
            GLES20.glGetProgramiv(programs[i], GLES20.GL_LINK_STATUS, ok, 0);
            if (ok[0] == 0) Log.e(TAG, "link " + i + ": " + GLES20.glGetProgramInfoLog(programs[i]));
        }
        quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(new float[]{-1, -1, 1, -1, -1, 1, 1, 1}).position(0);

        menuTex = texture(GLES20.GL_TEXTURE_2D);
        splashTex = texture(GLES20.GL_TEXTURE_2D);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, splash(), 0);
        dialogTex = texture(GLES20.GL_TEXTURE_2D);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, dialog(), 0);
        photoTex = texture(GLES20.GL_TEXTURE_2D);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT);
        movieTex = texture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES);
        movieTexture = new SurfaceTexture(movieTex);
        movieTexture.setOnFrameAvailableListener(t -> frameAvailable = true);
        Surface surface = new Surface(movieTexture);
        Matrix.setIdentityM(movieMatrix, 0);
        webTex = texture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES);
        webTexture = new SurfaceTexture(webTex);
        webTexture.setDefaultBufferSize(Browser.WIDTH, Browser.HEIGHT);
        webTexture.setOnFrameAvailableListener(t -> webFrame = true);
        Surface page = new Surface(webTexture);
        Matrix.setIdentityM(webMatrix, 0);
        cameraTex = texture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES);
        cameraTexture = new SurfaceTexture(cameraTex);
        cameraTexture.setOnFrameAvailableListener(t -> cameraFrame = true);
        Matrix.setIdentityM(cameraMatrix, 0);
        handler.post(this::openCamera);
        pcTex = texture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES);
        pcTexture = new SurfaceTexture(pcTex);
        pcTexture.setOnFrameAvailableListener(t -> pcFrame = true);
        Surface screen = new Surface(pcTexture);
        Matrix.setIdentityM(pcMatrix, 0);
        handler.post(() -> {
            pcSurface = screen;
            connectPc();
        });
        handler.post(() -> {
            webSurface = page;
            if (webWaiting) {
                webWaiting = false;
                browser.open(page);
            }
        });
        coaster.init();
        menuDirty = true;
        handler.post(() -> {
            movieSurface = surface;
            if (waiting != null) play(waiting);
        });
    }

    // Logo e nome do app, usados na abertura.
    private Bitmap splash() {
        Bitmap b = Bitmap.createBitmap(1024, 768, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        int id = getResources().getIdentifier("logo", "drawable", getPackageName());
        Bitmap logo = BitmapFactory.decodeResource(getResources(), id);
        c.drawBitmap(logo, null, new android.graphics.Rect(282, 40, 742, 500), new Paint(Paint.FILTER_BITMAP_FLAG));
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Color.WHITE);
        p.setTypeface(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL));
        p.setTextSize(150);
        p.setLetterSpacing(0.12f);
        c.drawText("VRApp", 512, 660, p);
        p.setTextSize(40);
        p.setColor(0xFF8FD8E0);
        p.setLetterSpacing(0.3f);
        c.drawText("SEU GEAR VR DE VOLTA", 512, 735, p);
        return b;
    }

    // Acorde curto e suave, sintetizado, para a abertura.
    private static void chime() {
        new Thread(() -> {
            int rate = 44100, n = rate * 2;
            short[] pcm = new short[n];
            double[] notes = {261.63, 392.0, 523.25, 659.25};
            for (int i = 0; i < n; i++) {
                double t = i / (double) rate, v = 0;
                for (int k = 0; k < notes.length; k++) {
                    double d = t - k * 0.16;
                    if (d > 0) v += Math.sin(2 * Math.PI * notes[k] * d) * Math.min(1, d * 12) * Math.exp(-d * 2.2);
                }
                pcm[i] = (short) (v * 5000 * Math.min(1, (n - i) / 4000.0));
            }
            AudioTrack track = new AudioTrack(AudioManager.STREAM_MUSIC, rate, AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, n * 2, AudioTrack.MODE_STATIC);
            track.write(pcm, 0, n);
            track.play();
            try {
                Thread.sleep(2200);
            } catch (InterruptedException ignored) {
            }
            track.release();
        }).start();
    }

    private static Bitmap dialog() {
        // Metade de cima: sair. Metade de baixo: reposicionar o launcher.
        Bitmap b = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xF0141824);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(Color.WHITE);
        paint.setTextSize(78);
        c.drawText("Deseja sair do VRApp?", 512, 170, paint);
        paint.setTextSize(60);
        paint.setColor(0xFF4DE38A);
        c.drawText("Toque no touchpad: sair", 512, 320, paint);
        paint.setColor(0xFFB8C0D0);
        c.drawText("Botão voltar: continuar", 512, 420, paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(70);
        c.drawText("Trazer o launcher para cá?", 512, 682, paint);
        paint.setTextSize(60);
        paint.setColor(0xFF4DE38A);
        c.drawText("Toque no touchpad: sim", 512, 832, paint);
        paint.setColor(0xFFB8C0D0);
        c.drawText("Botão voltar: não", 512, 932, paint);
        return b;
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int w, int h) {
        width = w;
        height = h;
        GLES20.glViewport(0, 0, w, h);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        if (!worn) {
            GLES20.glClearColor(0, 0, 0, 1);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            return;
        }
        // Espera o quadro anterior terminar: sem fila, o sensor é lido mais perto da exibição.
        GLES20.glFinish();
        if (++frames == 300) {
            long now = System.nanoTime();
            Log.i(TAG, "tela " + mode + " fps=" + Math.round(300e9 / (now - fpsStart)));
            frames = 0;
            fpsStart = now;
        }
        float[] m = new float[9];
        float[] w = new float[3];
        synchronized (rotation) {
            System.arraycopy(rotation, 0, m, 0, 9);
            System.arraycopy(gyro, 0, w, 0, 3);
        }
        m = predict(m, w);
        boolean flipped = getDisplay().getRotation() == Surface.ROTATION_270;
        // Eixos da tela em coordenadas do aparelho; o olhar atravessa o celular (-Z).
        float[] r = mul(m, flipped ? new float[]{0, 1, 0} : new float[]{0, -1, 0});
        float[] u = mul(m, flipped ? new float[]{-1, 0, 0} : new float[]{1, 0, 0});
        float[] f = mul(m, new float[]{0, 0, -1});
        if (recenter && !snap && (f[0] != 0 || f[1] != 0)) {
            // Rumo pela frente e pelo topo da cabeça: continua estável olhando para baixo.
            yawOffset = (float) Math.atan2(f[0] * u[2] - u[0] * f[2], f[1] * u[2] - u[1] * f[2]);
            // Até 20 graus o painel fica nivelado; além disso acompanha o olhar (ex.: deitado).
            float pitch = (float) Math.asin(Math.max(-1f, Math.min(1f, f[2])));
            panelTilt = Math.abs(pitch) < 0.35f ? 0f : Math.max(-1.2f, Math.min(1.2f, pitch));
            recenter = false;
        }
        yaw(r);
        yaw(u);
        yaw(f);

        if (fixedView) {
            r = new float[]{1, 0, 0};
            u = new float[]{0, 0, 1};
            f = new float[]{0, 1, 0};
            panelTilt = 0;
        }

        int current = mode;
        // Direção do olhar vista pelo painel inclinado.
        float cs = (float) Math.cos(panelTilt), sn = (float) Math.sin(panelTilt);
        float[] onPanel = {f[0], f[1] * cs + f[2] * sn, f[2] * cs - f[1] * sn};
        // Mais de 50 graus longe do launcher por 5 s: oferece trazê-lo.
        if (current == Shaders.HOME && !confirmExit && !recenter && onPanel[1] < 0.64f) {
            if (awaySince == 0) awaySince = System.nanoTime();
            else if (!adjustRefused && System.nanoTime() - awaySince > AWAY_NANOS) askAdjust = true;
        } else {
            awaySince = 0;
            askAdjust = false;
            if (current != Shaders.HOME || onPanel[1] >= 0.64f) adjustRefused = false;
        }
        if (current == Shaders.SPLASH) {
            if (splashStart == 0) {
                splashStart = System.nanoTime();
                recenter = true;
                chime();
            } else if (System.nanoTime() - splashStart > 4_000_000_000L) {
                handler.post(() -> {
                    if (mode == Shaders.SPLASH) showHome();
                });
            }
        }
        if (frameAvailable) {
            frameAvailable = false;
            movieTexture.updateTexImage();
            movieTexture.getTransformMatrix(movieMatrix);
        }
        if (webFrame) {
            webFrame = false;
            webTexture.updateTexImage();
            webTexture.getTransformMatrix(webMatrix);
        }
        if (cameraFrame) {
            cameraFrame = false;
            cameraTexture.updateTexImage();
            cameraTexture.getTransformMatrix(cameraMatrix);
        }
        if (pcFrame) {
            pcFrame = false;
            pcTexture.updateTexImage();
            pcTexture.getTransformMatrix(pcMatrix);
        }
        Bitmap photo = pendingPhoto;
        if (photo != null) {
            pendingPhoto = null;
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, photoTex);
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, photo, 0);
        }
        if (current == Shaders.HOME || current == Shaders.AR && arMenu) {
            synchronized (menu) {
                int h = menu.hit(onPanel);
                if (h != hover) {
                    hover = h;
                    menuDirty = true;
                }
                if (menuDirty) {
                    menuDirty = false;
                    Bitmap b = menu.draw(h);
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, menuTex);
                    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
                    b.recycle();
                }
            }
        }

        if (current == Shaders.WORLD) {
            coaster.render(r, u, f);
            GLES20.glViewport(0, 0, width, height);
        }

        if (current == Shaders.SOLAR) {
            Bitmap text = solar.update(f);
            if (text != null) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, menuTex);
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, text, 0);
                text.recycle();
            }
        }

        if (current == Shaders.TARGET) {
            Bitmap text = targets.update(f);
            if (text != null) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, menuTex);
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, text, 0);
                text.recycle();
            }
        }

        if (current == Shaders.QUIZ) {
            Bitmap panel = quiz.update(f);
            if (panel != null) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, menuTex);
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, panel, 0);
                panel.recycle();
            }
        }

        if (current == Shaders.ISLAND) {
            Bitmap text = island.update(f);
            if (text != null) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, menuTex);
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, text, 0);
                text.recycle();
            }
        }

        if (current == Shaders.BROWSER) {
            Bitmap bar = browser.update(f);
            if (bar != null) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, menuTex);
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bar, 0);
                bar.recycle();
            }
        }

        if (current == Shaders.MONITOR) {
            Bitmap notice = pc.panel();
            if (notice != null) {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, menuTex);
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, notice, 0);
                notice.recycle();
            }
        }

        int program = programs[current];
        GLES20.glUseProgram(program);
        GLES20.glUniform3fv(at(program, "R"), 1, r, 0);
        GLES20.glUniform3fv(at(program, "U"), 1, u, 0);
        GLES20.glUniform3fv(at(program, "F"), 1, f, 0);
        GLES20.glUniform1f(at(program, "aspect"), width / (float) height);
        GLES20.glUniform1f(at(program, "zoom"), zoom);
        GLES20.glUniform1f(at(program, "tilt"), panelTilt);
        GLES20.glUniform1f(at(program, "time"),
                (System.nanoTime() - (current == Shaders.SPLASH ? splashStart : start)) * 1e-9f);
        GLES20.glUniform1f(at(program, "vol"),
                System.currentTimeMillis() < volumeUntil ? volumeLevel : -1f);
        long since = backSince;
        float held = since == 0 ? 0 : System.currentTimeMillis() - since;
        GLES20.glUniform1f(at(program, "hold"), held > 600 ? held / HOLD_MS : 0f);
        GLES20.glUniform1i(at(program, "ask"), confirmExit ? 1 : askAdjust ? 2 : 0);

        bind(1, GLES20.GL_TEXTURE_2D, dialogTex);
        GLES20.glUniform1i(at(program, "dlg"), 1);
        bind(2, GLES11Ext.GL_TEXTURE_EXTERNAL_OES, movieTex);
        GLES20.glUniform1i(at(program, "movie"), 2);
        GLES20.glUniformMatrix4fv(at(program, "movieMatrix"), 1, false, movieMatrix, 0);
        GLES20.glUniform1f(at(program, "movieAspect"), movieAspect);
        bind(0, GLES20.GL_TEXTURE_2D, current == Shaders.PHOTO ? photoTex
                : current == Shaders.SPLASH ? splashTex : menuTex);
        GLES20.glUniform1i(at(program, "menu"), 0);
        GLES20.glUniform1i(at(program, "photo"), 0);

        if (current == Shaders.WORLD) {
            bind(3, GLES20.GL_TEXTURE_2D, coaster.eyes[0]);
            bind(4, GLES20.GL_TEXTURE_2D, coaster.eyes[1]);
            GLES20.glUniform1i(at(program, "eyeL"), 3);
            GLES20.glUniform1i(at(program, "eyeR"), 4);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        }

        if (current == Shaders.SOLAR) {
            GLES20.glUniform4fv(at(program, "body"), Solar.COUNT, solar.bodies, 0);
            GLES20.glUniform1fv(at(program, "orbit"), Solar.ORBIT.length, Solar.ORBIT, 0);
            GLES20.glUniform3fv(at(program, "cam"), 1, solar.camera, 0);
            GLES20.glUniform4fv(at(program, "label"), 1, solar.label, 0);
        }

        if (current == Shaders.TARGET) {
            GLES20.glUniform4fv(at(program, "target"), Targets.COUNT, targets.targets, 0);
            GLES20.glUniform4fv(at(program, "burst"), 1, targets.burst, 0);
            GLES20.glUniform4fv(at(program, "label"), 1, targets.label, 0);
        }

        if (current == Shaders.ISLAND) {
            GLES20.glUniform4fv(at(program, "ball"), Island.BALLS, island.balls, 0);
            GLES20.glUniform1fv(at(program, "kind"), Island.BALLS, island.kind, 0);
            GLES20.glUniform2fv(at(program, "heading"), 1, island.heading, 0);
            GLES20.glUniform4fv(at(program, "label"), 1, island.label, 0);
        }

        if (current == Shaders.BROWSER) {
            // a página entra no lugar do vídeo
            bind(2, GLES11Ext.GL_TEXTURE_EXTERNAL_OES, webTex);
            GLES20.glUniformMatrix4fv(at(program, "movieMatrix"), 1, false, webMatrix, 0);
            GLES20.glUniform4fv(at(program, "bar"), 1, browser.panel, 0);
            GLES20.glUniform1f(at(program, "barHeight"), browser.panelHeight);
            GLES20.glUniform2fv(at(program, "pointer"), 1, browser.cursor, 0);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        }

        if (current == Shaders.AR) {
            bind(2, GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTex);
            GLES20.glUniformMatrix4fv(at(program, "movieMatrix"), 1, false, cameraMatrix, 0);
            GLES20.glUniform2fv(at(program, "lens"), 1, passthrough.view, 0);
            GLES20.glUniform1f(at(program, "flip"), flipped ? 1f : 0f);
            GLES20.glUniform1f(at(program, "menuOn"), arMenu ? 1f : 0f);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        }

        if (current == Shaders.MONITOR) {
            bind(2, GLES11Ext.GL_TEXTURE_EXTERNAL_OES, pcTex);
            GLES20.glUniformMatrix4fv(at(program, "movieMatrix"), 1, false, pcMatrix, 0);
            GLES20.glUniform1f(at(program, "live"), pc.showing ? 1f : 0f);
            GLES20.glUniform1f(at(program, "notice"), pc.showing ? 0f : 1f);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        }

        GLES20.glEnableVertexAttribArray(0);
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }

    private static int at(int program, String name) {
        return GLES20.glGetUniformLocation(program, name);
    }

    private static void bind(int unit, int target, int texture) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit);
        GLES20.glBindTexture(target, texture);
    }

    // Prevê onde a cabeça estará quando o quadro aparecer.
    private static float[] predict(float[] m, float[] w) {
        float speed = (float) Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]);
        float t = PREDICT * Math.min(1f, speed / 0.3f);   // parado, prevê pouco para não tremer
        return rotate(m, w[0] * t, w[1] * t, w[2] * t);
    }

    // m * exp(v), v em radianos nos eixos do aparelho (fórmula de Rodrigues).
    private static float[] rotate(float[] m, float vx, float vy, float vz) {
        float a = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (a < 1e-7f) return m.clone();
        float x = vx / a, y = vy / a, z = vz / a;
        float c = (float) Math.cos(a), s = (float) Math.sin(a), t = 1 - c;
        float[] d = {
                t * x * x + c, t * x * y - s * z, t * x * z + s * y,
                t * x * y + s * z, t * y * y + c, t * y * z - s * x,
                t * x * z - s * y, t * y * z + s * x, t * z * z + c};
        float[] out = new float[9];
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++)
                out[i * 3 + j] = m[i * 3] * d[j] + m[i * 3 + 1] * d[3 + j] + m[i * 3 + 2] * d[6 + j];
        return out;
    }

    private static float[] mul(float[] m, float[] v) {
        return new float[]{
                m[0] * v[0] + m[1] * v[1] + m[2] * v[2],
                m[3] * v[0] + m[4] * v[1] + m[5] * v[2],
                m[6] * v[0] + m[7] * v[1] + m[8] * v[2]};
    }

    // Gira em torno do eixo vertical para que "frente" seja a direção do último recentro.
    private void yaw(float[] v) {
        float c = (float) Math.cos(yawOffset), s = (float) Math.sin(yawOffset);
        float x = v[0] * c - v[1] * s, y = v[0] * s + v[1] * c;
        v[0] = x;
        v[1] = y;
    }
}
