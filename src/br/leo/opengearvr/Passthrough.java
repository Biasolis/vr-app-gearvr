package br.leo.opengearvr;

import android.app.Activity;
import android.content.Context;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.Range;
import android.util.Size;
import android.util.SizeF;
import android.view.Surface;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Câmera traseira ao vivo, para ver o mundo real de dentro do headset. Nada é gravado. */
final class Passthrough {
    private static final String TAG = "OpenGearVR";

    private static final class Lens {
        String id;
        float tanX, tanY;          // meia abertura na horizontal e vertical (deitado)
        Size size;
        Range<Integer> fps;
    }

    /** Meia abertura da câmera em uso, para o shader. */
    final float[] view = {1f, 0.75f};

    private final Activity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Lens> lenses = new ArrayList<>();
    private CameraDevice device;
    private int current;
    private int generation;          // descarta aberturas que chegam depois de fechar

    Passthrough(Activity activity) {
        this.activity = activity;
    }

    private CameraManager manager() {
        return (CameraManager) activity.getSystemService(Context.CAMERA_SERVICE);
    }

    private void find() {
        if (!lenses.isEmpty()) return;
        try {
            for (String id : manager().getCameraIdList()) {
                CameraCharacteristics c = manager().getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (facing == null || facing != CameraCharacteristics.LENS_FACING_BACK) continue;
                float[] focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                SizeF sensor = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
                Lens lens = new Lens();
                lens.id = id;
                lens.tanX = sensor.getWidth() / (2 * focal[0]);
                lens.tanY = sensor.getHeight() / (2 * focal[0]);
                // maior imagem 4:3 até 1440 de largura
                for (Size s : c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                        .getOutputSizes(SurfaceTexture.class)) {
                    if (s.getWidth() > 1440 || s.getWidth() * 3 != s.getHeight() * 4) continue;
                    if (lens.size == null || s.getWidth() > lens.size.getWidth()) lens.size = s;
                }
                if (lens.size == null) continue;
                for (Range<Integer> r : c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)) {
                    if (r.getUpper() == 30 && (lens.fps == null || r.getLower() > lens.fps.getLower())) lens.fps = r;
                }
                Log.i(TAG, "camera " + id + " abertura " + Math.round(2 * Math.toDegrees(Math.atan(lens.tanX)))
                        + " graus " + lens.size);
                lenses.add(lens);
            }
            // a mais aberta primeiro
            Collections.sort(lenses, (a, b) -> Float.compare(b.tanX, a.tanX));
        } catch (Exception e) {
            Log.e(TAG, "cameras", e);
        }
    }

    /** Passa para a próxima câmera traseira (chame open em seguida). */
    void next() {
        if (!lenses.isEmpty()) current = (current + 1) % lenses.size();
    }

    void open(SurfaceTexture texture) {
        close();
        find();
        if (lenses.isEmpty()) return;
        Lens lens = lenses.get(current);
        view[0] = lens.tanX;
        view[1] = lens.tanY;
        texture.setDefaultBufferSize(lens.size.getWidth(), lens.size.getHeight());
        Surface surface = new Surface(texture);
        int mine = generation;
        try {
            manager().openCamera(lens.id, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice camera) {
                    if (mine != generation) {
                        camera.close();
                        return;
                    }
                    device = camera;
                    start(camera, surface, lens, mine);
                }

                @Override
                public void onDisconnected(CameraDevice camera) {
                    camera.close();
                }

                @Override
                public void onError(CameraDevice camera, int error) {
                    Log.e(TAG, "erro na camera " + error);
                    camera.close();
                }
            }, handler);
        } catch (SecurityException e) {
            Log.e(TAG, "sem permissao de camera");
        } catch (Exception e) {
            Log.e(TAG, "nao abriu a camera", e);
        }
    }

    @SuppressWarnings("deprecation")
    private void start(CameraDevice camera, Surface surface, Lens lens, int mine) {
        try {
            CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            request.addTarget(surface);
            if (lens.fps != null) request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, lens.fps);
            camera.createCaptureSession(Collections.singletonList(surface), new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession session) {
                    if (mine != generation) return;
                    try {
                        session.setRepeatingRequest(request.build(), null, handler);
                        Log.i(TAG, "camera " + lens.id + " ao vivo");
                    } catch (Exception e) {
                        Log.e(TAG, "sem imagem da camera", e);
                    }
                }

                @Override
                public void onConfigureFailed(CameraCaptureSession session) {
                    Log.e(TAG, "camera nao configurou");
                }
            }, handler);
        } catch (Exception e) {
            Log.e(TAG, "sessao da camera", e);
        }
    }

    void close() {
        generation++;
        if (device != null) device.close();
        device = null;
    }
}
