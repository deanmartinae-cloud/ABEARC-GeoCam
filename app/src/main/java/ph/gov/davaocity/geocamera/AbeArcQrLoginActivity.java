package ph.gov.davaocity.geocamera;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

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

import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AbeArcQrLoginActivity extends AppCompatActivity {
    private static final int REQUEST_CAMERA = 61;

    private PreviewView previewView;
    private final MultiFormatReader qrReader = new MultiFormatReader();
    private ExecutorService cameraExecutor;
    private volatile boolean processingResult = false;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cameraExecutor = Executors.newSingleThreadExecutor();
        configureQrReader();
        buildUi();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQUEST_CAMERA);
        }
    }

    @Override protected void onDestroy() {
        if (cameraExecutor != null) cameraExecutor.shutdown();
        super.onDestroy();
    }

    @Override public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CAMERA && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            Toast.makeText(this, "Camera permission is required to scan QR login.", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        previewView = new PreviewView(this);
        root.addView(previewView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        TextView hint = new TextView(this);
        hint.setText("Scan ABEARC QR Login");
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(18f);
        hint.setGravity(Gravity.CENTER);
        hint.setBackgroundColor(0x99000000);
        hint.setPadding(24, 18, 24, 18);
        FrameLayout.LayoutParams hintLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        root.addView(hint, hintLp);
        setContentView(root);
    }

    private void configureQrReader() {
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        qrReader.setHints(hints);
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> providerFuture = ProcessCameraProvider.getInstance(this);
        providerFuture.addListener(() -> {
            try {
                ProcessCameraProvider provider = providerFuture.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(cameraExecutor, this::analyzeFrame);

                provider.unbindAll();
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis);
            } catch (Exception e) {
                Toast.makeText(this, "QR scanner failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                finish();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void analyzeFrame(@NonNull ImageProxy image) {
        try {
            if (processingResult) return;
            Result result = decodeQrFromImage(image);
            if (result == null) return;
            processingResult = true;
            handleQrPayload(result.getText());
        } finally {
            image.close();
        }
    }

    private Result decodeQrFromImage(@NonNull ImageProxy image) {
        try {
            int width = image.getWidth();
            int height = image.getHeight();
            byte[] luminance = copyLuminancePlane(image);
            if (luminance == null) return null;
            LuminanceSource source = new PlanarYUVLuminanceSource(
                    luminance, width, height, 0, 0, width, height, false);
            Result result = decodeQrSource(source);
            if (result != null) return result;
            if (source.isRotateSupported()) return decodeQrSource(source.rotateCounterClockwise());
        } catch (Exception ignored) {
        }
        return null;
    }

    private byte[] copyLuminancePlane(@NonNull ImageProxy image) {
        ImageProxy.PlaneProxy[] planes = image.getPlanes();
        if (planes.length == 0) return null;
        ImageProxy.PlaneProxy yPlane = planes[0];
        ByteBuffer buffer = yPlane.getBuffer().duplicate();
        int width = image.getWidth();
        int height = image.getHeight();
        int rowStride = yPlane.getRowStride();
        int pixelStride = yPlane.getPixelStride();
        byte[] luminance = new byte[width * height];
        for (int y = 0; y < height; y++) {
            int rowStart = y * rowStride;
            for (int x = 0; x < width; x++) {
                int bufferIndex = rowStart + x * pixelStride;
                if (bufferIndex >= buffer.limit()) return luminance;
                luminance[y * width + x] = buffer.get(bufferIndex);
            }
        }
        return luminance;
    }

    private Result decodeQrSource(@NonNull LuminanceSource source) {
        try {
            return qrReader.decodeWithState(new BinaryBitmap(new HybridBinarizer(source)));
        } catch (ReaderException ignored) {
            return null;
        } finally {
            qrReader.reset();
        }
    }

    private void handleQrPayload(String text) {
        cameraExecutor.execute(() -> {
            try {
                JSONObject payload = new JSONObject(String.valueOf(text == null ? "" : text).trim());
                if (!"abearc-mobile-login".equals(payload.optString("type"))) {
                    throw new Exception("This is not an ABEARC QR login code.");
                }
                String serverUrl = payload.optString("server_url", "");
                String qrToken = payload.optString("qr_token", "");
                String username = AbeArcClient.exchangeQrLogin(this, serverUrl, qrToken);
                runOnUiThread(() -> {
                    Toast.makeText(this, username.isEmpty() ? "Linked to ABEARC account." : "Linked as " + username + ".", Toast.LENGTH_SHORT).show();
                    finish();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    Toast.makeText(this, e.getMessage() == null ? "QR sign in failed." : e.getMessage(), Toast.LENGTH_LONG).show();
                    processingResult = false;
                });
            }
        });
    }
}
