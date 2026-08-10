package ph.gov.davaocity.geocamera;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LiveData;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class QrLoginActivity extends AppCompatActivity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final MultiFormatReader qrReader = new MultiFormatReader();
    private volatile boolean handled;
    private PreviewView previewView;
    private Camera camera;
    private float currentZoom = 1f, minZoom = 1f, maxZoom = 1f;
    private int qrMissCount = 0;
    private long lastQrAutoZoomAt = 0L;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        qrReader.setHints(hints);

        previewView = new PreviewView(this);
        QrScannerOverlayView frame = new QrScannerOverlayView(this);
        TextView label = new TextView(this);
        label.setText("Scan ABEARC QR Login");
        label.setTextColor(0xffffffff);
        label.setTextSize(18f);
        label.setGravity(Gravity.CENTER);
        label.setBackgroundColor(0x99000000);
        label.setPadding(20, 18, 20, 18);
        FrameLayout root = new FrameLayout(this);
        root.addView(previewView, new FrameLayout.LayoutParams(-1, -1));
        root.addView(frame, new FrameLayout.LayoutParams(-1, -1));
        frame.setScanning(true);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        root.addView(label, lp);
        setContentView(root);

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera(previewView);
        } else {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 44);
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 44 && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startCamera(previewView);
        } else {
            Toast.makeText(this, "Camera permission is required to scan QR login.", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private void startCamera(PreviewView previewView) {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                Preview preview = new Preview.Builder().build();
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(executor, this::analyze);
                provider.unbindAll();
                camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis);
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                setupAutoZoomState();
            } catch (Exception e) {
                Toast.makeText(this, "QR scanner failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                finish();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void analyze(@NonNull ImageProxy image) {
        try {
            if (handled) return;
            Result result = decode(image);
            if (result == null) {
                maybeAutoZoomForQr();
                return;
            }
            qrMissCount = 0;
            handled = true;
            executor.execute(() -> {
                try {
                    AbeArcClient.linkFromQr(this, result.getText());
                    new Handler(Looper.getMainLooper()).post(() -> {
                        Toast.makeText(this, "Linked to ABEARC account.", Toast.LENGTH_LONG).show();
                        finish();
                    });
                } catch (Exception e) {
                    handled = false;
                    new Handler(Looper.getMainLooper()).post(() ->
                            Toast.makeText(this, e.getMessage() == null ? "Invalid ABEARC QR login code." : e.getMessage(), Toast.LENGTH_LONG).show());
                }
            });
        } finally {
            image.close();
        }
    }

    private void setupAutoZoomState() {
        if (camera == null) return;
        LiveData<androidx.camera.core.ZoomState> zoomState = camera.getCameraInfo().getZoomState();
        androidx.camera.core.ZoomState state = zoomState.getValue();
        if (state != null) {
            minZoom = state.getMinZoomRatio();
            maxZoom = state.getMaxZoomRatio();
            currentZoom = state.getZoomRatio();
        }
        zoomState.observe(this, zs -> {
            minZoom = zs.getMinZoomRatio();
            maxZoom = zs.getMaxZoomRatio();
            currentZoom = zs.getZoomRatio();
        });
    }

    private void maybeAutoZoomForQr() {
        if (camera == null || maxZoom <= minZoom || handled) return;
        long now = System.currentTimeMillis();
        if (++qrMissCount < 6 || now - lastQrAutoZoomAt < 1800L) return;
        qrMissCount = 0;
        lastQrAutoZoomAt = now;
        float cap = Math.min(maxZoom, 3f);
        if (currentZoom >= cap - 0.05f) return;
        float next = Math.min(cap, Math.max(currentZoom * 1.35f, currentZoom + 0.35f));
        camera.getCameraControl().setZoomRatio(next);
        currentZoom = next;
    }

    private Result decode(@NonNull ImageProxy image) {
        try {
            int width = image.getWidth();
            int height = image.getHeight();
            byte[] luminance = copyLuminancePlane(image);
            LuminanceSource source = new PlanarYUVLuminanceSource(luminance, width, height, 0, 0, width, height, false);
            Result result = decodeSource(source);
            if (result != null) return result;
            LuminanceSource rotated = source.rotateCounterClockwise();
            result = decodeSource(rotated);
            return result != null ? result : decodeSource(rotated.rotateCounterClockwise());
        } catch (Exception ignored) {
            return null;
        }
    }

    private byte[] copyLuminancePlane(@NonNull ImageProxy image) {
        ImageProxy.PlaneProxy yPlane = image.getPlanes()[0];
        ByteBuffer buffer = yPlane.getBuffer().duplicate();
        int width = image.getWidth();
        int height = image.getHeight();
        int rowStride = yPlane.getRowStride();
        int pixelStride = yPlane.getPixelStride();
        byte[] luminance = new byte[width * height];
        for (int y = 0; y < height; y++) {
            int rowStart = y * rowStride;
            for (int x = 0; x < width; x++) {
                int index = rowStart + x * pixelStride;
                if (index < buffer.limit()) luminance[y * width + x] = buffer.get(index);
            }
        }
        return luminance;
    }

    private Result decodeSource(@NonNull LuminanceSource source) {
        try {
            return qrReader.decodeWithState(new BinaryBitmap(new HybridBinarizer(source)));
        } catch (ReaderException ignored) {
            return null;
        } finally {
            qrReader.reset();
        }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
