package br.leo.opengearvr;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Build;
import android.util.Log;
import android.view.Surface;

import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Arrays;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Recebe a tela do PC (programa pc/vrapp_monitor.py) e decodifica na superfície dada.
 * A conexão é TLS; o certificado do PC é fixado no primeiro pareamento.
 */
final class PcMonitor {
    private static final String TAG = "OpenGearVR";
    private static final int PORT = 47800, DISCOVERY_PORT = 47801;

    private final SharedPreferences store;
    private volatile Thread worker;
    private volatile Socket socket;
    private volatile String title = "", detail = "";
    private volatile boolean dirty;
    volatile boolean showing;          // há imagem na tela

    PcMonitor(SharedPreferences store) {
        this.store = store;
    }

    boolean running() {
        return worker != null;
    }

    void start(Surface surface) {
        stop();
        Thread t = new Thread(() -> run(surface), "monitor-pc");
        worker = t;
        t.start();
    }

    void stop() {
        worker = null;
        showing = false;
        Socket s = socket;
        socket = null;
        if (s != null) {
            new Thread(() -> {
                try {
                    s.close();
                } catch (IOException ignored) {
                }
            }).start();
        }
    }

    /** Toque na tela de erro: esquece o PC pareado para parear de novo. */
    void forget() {
        store.edit().remove("pcCert").apply();
    }

    private void status(String newTitle, String newDetail) {
        title = newTitle;
        detail = newDetail;
        dirty = true;
    }

    /** Painel de situação quando muda, senão null. */
    Bitmap panel() {
        if (!dirty) return null;
        dirty = false;
        Bitmap b = Bitmap.createBitmap(1024, 384, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xE0101426);
        c.drawRoundRect(new RectF(0, 0, 1024, 384), 40, 40, p);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Color.WHITE);
        p.setTextSize(90);
        String head = title;
        while (p.measureText(head) > 980) p.setTextSize(p.getTextSize() - 2);
        c.drawText(head, 512, 160, p);
        p.setColor(0xFF8FD8E0);
        p.setTextSize(48);
        while (p.measureText(detail) > 980) p.setTextSize(p.getTextSize() - 2);
        c.drawText(detail, 512, 280, p);
        return b;
    }

    private static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder();
        for (byte b : bytes) s.append(String.format("%02x", b & 0xff));
        return s.toString();
    }

    private static byte[] sha256(byte[] data) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(data);
    }

    private String token() {
        String t = store.getString("pcToken", null);
        if (t == null) {
            byte[] raw = new byte[32];
            new SecureRandom().nextBytes(raw);
            t = hex(raw);
            store.edit().putString("pcToken", t).apply();
        }
        return t;
    }

    // Procura o programa na rede; sem resposta, tenta o cabo (adb reverse).
    private String find() {
        try (DatagramSocket udp = new DatagramSocket()) {
            udp.setBroadcast(true);
            udp.setSoTimeout(1500);
            byte[] ask = "VRAPP_DISCOVER".getBytes(StandardCharsets.US_ASCII);
            udp.send(new DatagramPacket(ask, ask.length, InetAddress.getByName("255.255.255.255"), DISCOVERY_PORT));
            DatagramPacket answer = new DatagramPacket(new byte[64], 64);
            udp.receive(answer);
            return answer.getAddress().getHostAddress();
        } catch (IOException e) {
            return "127.0.0.1";
        }
    }

    private void run(Surface surface) {
        Thread me = Thread.currentThread();
        MediaCodec codec = null;
        SSLSocket tls = null;
        final String[] seen = new String[1];
        try {
            status("Procurando o PC...", "Abra o vrapp_monitor.py no computador");
            String host = find();
            String pinned = store.getString("pcCert", null);
            TrustManager pin = new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
                    throw new CertificateException("nao usado");
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
                    try {
                        seen[0] = hex(sha256(chain[0].getEncoded()));
                    } catch (Exception e) {
                        throw new CertificateException(e);
                    }
                    if (pinned != null && !pinned.equals(seen[0])) throw new CertificateException("outro PC");
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            };
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[]{pin}, null);
            Socket plain = new Socket();
            socket = plain;
            plain.connect(new InetSocketAddress(host, PORT), 3000);
            tls = (SSLSocket) context.getSocketFactory().createSocket(plain, host, PORT, true);
            tls.setSoTimeout(10000);
            tls.startHandshake();
            InputStream in = tls.getInputStream();
            tls.getOutputStream().write(("HELLO " + token() + "\n").getBytes(StandardCharsets.US_ASCII));
            tls.getOutputStream().flush();
            String answer = line(in);
            if (answer.equals("PAIR")) {
                byte[] digest = sha256((seen[0] + token()).getBytes(StandardCharsets.US_ASCII));
                long number = Integer.toUnsignedLong(ByteBuffer.wrap(digest, 0, 4).getInt()) % 1_000_000;
                status("Código " + String.format("%06d", number), "Confira no PC e responda s para autorizar");
                tls.setSoTimeout(180000);
                answer = line(in);
                tls.setSoTimeout(10000);
            }
            if (!answer.startsWith("OK")) {
                status("Não autorizado", "Toque para tentar de novo");
                return;
            }
            store.edit().putString("pcCert", seen[0]).apply();
            status("Conectado", "Recebendo a imagem...");

            codec = MediaCodec.createDecoderByType("video/avc");
            MediaFormat format = MediaFormat.createVideoFormat("video/avc", 1920, 1080);
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 2 * 1024 * 1024);
            if (Build.VERSION.SDK_INT >= 30) format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
            codec.configure(format, surface, null, 0);
            codec.start();
            receive(me, in, codec);
            if (worker == me) status("O PC parou de transmitir", "Toque para tentar de novo");
        } catch (Exception e) {
            Log.e(TAG, "monitor: " + e);
            if (worker == me) {
                boolean changed = String.valueOf(e.getMessage()).contains("outro PC");
                status(changed ? "Este não é o PC pareado" : "Sem conexão com o PC",
                        changed ? "Toque para esquecer e parear de novo" : "Toque para tentar de novo");
            }
        } finally {
            showing = false;
            if (codec != null) {
                try {
                    codec.release();
                } catch (Exception ignored) {
                }
            }
            try {
                if (tls != null) tls.close();
            } catch (IOException ignored) {
            }
            if (worker == me) worker = null;
        }
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder s = new StringBuilder();
        int c;
        while ((c = in.read()) >= 0 && c != '\n' && s.length() < 100) s.append((char) c);
        return s.toString().trim();
    }

    // Separa o fluxo H.264 nos delimitadores de quadro (AUD) e entrega ao decodificador.
    private void receive(Thread me, InputStream in, MediaCodec codec) throws IOException {
        byte[] data = new byte[4 * 1024 * 1024];
        int length = 0, scan = 4, frames = 0;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long time = 0;
        while (worker == me) {
            int read = in.read(data, length, Math.min(65536, data.length - length));
            if (read < 0) return;
            length += read;
            int start = 0;
            for (int i = Math.max(scan, 4); i + 3 < length; i++) {
                if (data[i] == 0 && data[i + 1] == 0 && data[i + 2] == 1 && (data[i + 3] & 0x1f) == 9) {
                    int cut = data[i - 1] == 0 ? i - 1 : i;
                    if (cut - start < 8) continue;
                    feed(codec, data, start, cut - start, time += 16667);
                    start = cut;
                    int out;
                    while ((out = codec.dequeueOutputBuffer(info, 0)) >= 0) {
                        codec.releaseOutputBuffer(out, true);
                        showing = true;
                        if (++frames % 300 == 1) Log.i(TAG, "monitor: quadros " + frames);
                    }
                    i += 3;
                }
            }
            if (start > 0) {
                System.arraycopy(data, start, data, 0, length - start);
                length -= start;
            }
            scan = Math.max(4, length - 4);
            if (length == data.length) {
                Arrays.fill(data, (byte) 0);
                length = 0;
                scan = 4;
            }
        }
    }

    private void feed(MediaCodec codec, byte[] data, int from, int size, long time) {
        int index = codec.dequeueInputBuffer(20000);
        if (index < 0) return;                       // decodificador cheio: descarta o quadro
        ByteBuffer buffer = codec.getInputBuffer(index);
        buffer.clear();
        buffer.put(data, from, size);
        codec.queueInputBuffer(index, 0, size, time, 0);
    }
}
