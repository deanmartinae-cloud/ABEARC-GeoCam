package ph.gov.davaocity.geocamera;

import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ImageStampEditorActivity extends AppCompatActivity {
    private Uri imageUri;
    private ImageView preview;
    private TextView hintText;
    private Spinner stampPositionSpinner, qrPositionSpinner, logoSpinner, logoPositionSpinner;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Bitmap previewSource;
    private String importedLogoPath;
    private String stampText;
    private boolean initializing = true;

    private final ActivityResultLauncher<String> logoPicker = registerForActivityResult(
            new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) importLogo(uri);
            });

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_stamp_editor);
        enterImmersiveFullScreen();
        String u = getIntent().getStringExtra("uri");
        if (u != null) imageUri = Uri.parse(u);
        preview = findViewById(R.id.editorPreview);
        hintText = findViewById(R.id.editorHint);
        ImageButton back = findViewById(R.id.editorBack);
        View importLogo = findViewById(R.id.importLogoButton);
        View saveCopy = findViewById(R.id.saveCopyButton);
        stampPositionSpinner = findViewById(R.id.stampPositionSpinner);
        qrPositionSpinner = findViewById(R.id.qrPositionSpinner);
        logoSpinner = findViewById(R.id.logoSpinner);
        logoPositionSpinner = findViewById(R.id.logoPositionSpinner);

        setupSpinner(stampPositionSpinner, new String[]{"Bottom", "Top", "Left side", "Right side"});
        setupSpinner(qrPositionSpinner, new String[]{"QR Left", "QR Right"});
        setupSpinner(logoSpinner, new String[]{"Default logo", "No logo", "Imported logo"});
        setupSpinner(logoPositionSpinner, new String[]{"Top right", "Top left", "Bottom right", "Bottom left", "Inside panel right"});
        attachSpinnerListeners();

        back.setOnClickListener(v -> finish());
        importLogo.setOnClickListener(v -> logoPicker.launch("image/*"));
        saveCopy.setOnClickListener(v -> saveEditedCopy());
        loadPreviewSource();
    }

    private void setupSpinner(Spinner s, String[] values) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(adapter);
    }

    private void attachSpinnerListeners() {
        AdapterView.OnItemSelectedListener l = new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!initializing) updatePreview();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        };
        stampPositionSpinner.setOnItemSelectedListener(l);
        qrPositionSpinner.setOnItemSelectedListener(l);
        logoSpinner.setOnItemSelectedListener(l);
        logoPositionSpinner.setOnItemSelectedListener(l);
    }

    private GeoUtils.StampOptions currentOptions() {
        GeoUtils.StampOptions o = new GeoUtils.StampOptions();
        o.stampPosition = stripPrefix(stampPositionSpinner.getSelectedItem());
        o.qrPosition = String.valueOf(qrPositionSpinner.getSelectedItem()).contains("Right") ? "Right" : "Left";
        String logo = String.valueOf(logoSpinner.getSelectedItem());
        if (logo.contains("No")) o.logoMode = "None";
        else if (logo.contains("Imported")) o.logoMode = "Imported";
        else o.logoMode = "Default";
        o.logoPosition = stripPrefix(logoPositionSpinner.getSelectedItem());
        o.importedLogoPath = importedLogoPath;
        return o;
    }

    private String stripPrefix(Object value) {
        if (value == null) return "";
        return String.valueOf(value).replace("Stamp: ", "").replace("QR: ", "").replace("Logo: ", "").trim();
    }

    private void loadPreviewSource() {
        if (imageUri == null) return;
        hintText.setText("Loading editor preview...");
        worker.execute(() -> {
            Bitmap bmp = GeoUtils.loadScaledBitmap(this, imageUri, 1800, 1800);
            String desc = GeoUtils.readImageDescription(this, imageUri);
            if (desc == null || desc.trim().isEmpty()) desc = "GeoCamera";
            stampText = desc;
            previewSource = bmp;
            runOnUiThread(() -> {
                initializing = false;
                hintText.setText("Edit stamp presets, then save as a new copy. Original photo is not overwritten.");
                updatePreview();
            });
        });
    }

    private void updatePreview() {
        if (previewSource == null) return;
        hintText.setText("Updating preview...");
        final GeoUtils.StampOptions opts = currentOptions();
        worker.execute(() -> {
            try {
                Bitmap stamped = GeoUtils.stampBitmapCustom(this, previewSource, stampText, opts);
                runOnUiThread(() -> {
                    preview.setImageBitmap(stamped);
                    hintText.setText("Preview only. Tap Save / Export to create a new edited copy.");
                });
            } catch (Exception e) {
                String msg = e.getMessage();
                runOnUiThread(() -> hintText.setText("Preview failed: " + msg));
            }
        });
    }

    private void saveEditedCopy() {
        if (imageUri == null) return;
        hintText.setText("Saving edited copy...");
        final GeoUtils.StampOptions opts = currentOptions();
        worker.execute(() -> {
            try {
                Uri out = GeoUtils.saveEditedCopy(this, imageUri, stampText, opts);
                runOnUiThread(() -> {
                    Toast.makeText(this, "Edited copy saved.", Toast.LENGTH_LONG).show();
                    Intent scan = new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, out);
                    sendBroadcast(scan);
                    hintText.setText("Edited copy saved. You may go back to the gallery.");
                });
            } catch (Exception e) {
                String msg = e.getMessage();
                runOnUiThread(() -> Toast.makeText(this, "Save failed: " + msg, Toast.LENGTH_LONG).show());
            }
        });
    }

    private void importLogo(Uri uri) {
        try {
            File dir = new File(getFilesDir(), "logos");
            if (!dir.exists()) dir.mkdirs();
            File outFile = new File(dir, "imported_logo.png");
            try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(outFile)) {
                if (in == null) throw new IllegalStateException("Cannot open selected logo.");
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            importedLogoPath = outFile.getAbsolutePath();
            logoSpinner.setSelection(2);
            Toast.makeText(this, "Logo imported.", Toast.LENGTH_SHORT).show();
            updatePreview();
        } catch (Exception e) {
            Toast.makeText(this, "Logo import failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void enterImmersiveFullScreen() {
        getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN, android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) { super.onWindowFocusChanged(hasFocus); if (hasFocus) enterImmersiveFullScreen(); }
    @Override protected void onResume() { super.onResume(); enterImmersiveFullScreen(); }
    @Override protected void onDestroy() { super.onDestroy(); worker.shutdown(); }
}
