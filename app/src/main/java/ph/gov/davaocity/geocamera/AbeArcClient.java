package ph.gov.davaocity.geocamera;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.view.Gravity;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class AbeArcClient {
    private static final String PREFS = "abearc_secure";
    private static final String KEY_SERVER = "server_url";
    private static final String KEY_TOKEN = "token";
    private static final String KEY_USERNAME = "username";
    private static final String KEY_PASSWORD = "password";
    private static final String TAGS = "abedgeocam, geotagged, camera-upload";
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(2, TimeUnit.MINUTES)
            .readTimeout(2, TimeUnit.MINUTES)
            .build();
    private static volatile boolean startupUpdateCheckStarted;

    private Call activeCall;
    private volatile boolean cancelled;

    public interface Done { void run(boolean ok); }
    public interface UploadDone { void run(List<PhotoItem> uploadedPhotos); }
    private enum UploadDestination { MY_DRIVE, ABEARC_MAP }
    private interface DownloadProgress {
        void onProgress(long downloadedBytes, long totalBytes);
    }

    public static boolean isSignedIn(Context context) {
        SharedPreferences prefs = prefs(context);
        return !prefs.getString(KEY_TOKEN, "").isEmpty() && !prefs.getString(KEY_SERVER, "").isEmpty();
    }

    public static String signedInName(Context context) {
        return prefs(context).getString(KEY_USERNAME, "").trim();
    }

    public static void signOut(Context context) {
        prefs(context).edit().remove(KEY_TOKEN).remove(KEY_USERNAME).remove(KEY_PASSWORD).apply();
    }

    public static void manageAccount(Activity activity) {
        manageAccount(activity, null);
    }

    public static void manageAccount(Activity activity, Done changed) {
        AbeArcClient client = new AbeArcClient();
        if (!isSignedIn(activity)) {
            client.showSignInDialog(activity, ok -> {
                if (ok) toast(activity, "Linked to ABEARC account.");
                if (ok && changed != null) changed.run(true);
            });
            return;
        }
        String username = prefs(activity).getString(KEY_USERNAME, "");
        DialogUi.show(new AlertDialog.Builder(activity)
                .setTitle("ABEARC Account")
                .setMessage(username.isEmpty() ? "Sign out from ABEARC?" : "Signed in as " + username + ". Sign out from ABEARC?")
                .setPositiveButton("Sign Out", (d, w) -> {
                    signOut(activity);
                    toast(activity, "Signed out from ABEARC.");
                    if (changed != null) changed.run(true);
                })
                .setNegativeButton("Cancel", null)
                .create());
    }

    public static void send(Activity activity, List<PhotoItem> photos) {
        send(activity, photos, null);
    }

    public static void send(
            Activity activity,
            List<PhotoItem> photos,
            UploadDone uploadDone) {
        if (photos == null || photos.isEmpty() || !isSignedIn(activity)) return;
        DialogUi.showAbeArcDestinationChooser(
                activity,
                photos.size(),
                () -> sendTo(activity, photos, UploadDestination.MY_DRIVE, uploadDone),
                () -> sendTo(activity, photos, UploadDestination.ABEARC_MAP, uploadDone));
    }

    private static void sendTo(
            Activity activity,
            List<PhotoItem> photos,
            UploadDestination destination,
            UploadDone uploadDone) {
        AbeArcClient client = new AbeArcClient();
        client.ensureSignedIn(activity, ok -> {
            if (ok) client.upload(activity, photos, destination, false, uploadDone);
        });
    }

    public static void checkForUpdate(Activity activity) {
        AbeArcClient client = new AbeArcClient();
        client.ensureSignedIn(activity, ok -> {
            if (ok) client.checkUpdate(activity);
        });
    }

    public static void checkForUpdateInBackground(Activity activity) {
        if (startupUpdateCheckStarted || !isSignedIn(activity)) return;
        startupUpdateCheckStarted = true;
        AbeArcClient client = new AbeArcClient();
        EXECUTOR.execute(() -> {
            try {
                JSONObject latest = client.latestUpdate(activity);
                long current = currentVersionCode(activity);
                long available = latest.optLong("version_code", 0);
                if (!latest.optBoolean("available") || available <= current) return;
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing()
                            || (Build.VERSION.SDK_INT >= 17 && activity.isDestroyed())) return;
                    DialogUi.show(new AlertDialog.Builder(activity)
                            .setTitle("Update Available")
                            .setMessage("Version " + latest.optString("version", "") + " is available. Install update now?")
                            .setPositiveButton("Update", (d, w) -> client.downloadUpdate(activity))
                            .setNegativeButton("Later", null)
                            .create());
                });
            } catch (ExpiredToken e) {
            } catch (Exception ignored) {
                // Startup checks stay quiet so opening the camera is never interrupted by network errors.
            }
        });
    }

    private void ensureSignedIn(Activity activity, Done done) {
        if (isSignedIn(activity)) {
            done.run(true);
            return;
        }
        showSignInDialog(activity, done);
    }

    private void showSignInDialog(Activity activity, Done done) {
        SharedPreferences prefs = prefs(activity);
        int surface = ContextCompat.getColor(activity, R.color.colorSurface);
        int surfaceVariant = ContextCompat.getColor(activity, R.color.colorSurfaceVariant);
        int primary = ContextCompat.getColor(activity, R.color.colorTextPrimary);
        int secondary = ContextCompat.getColor(activity, R.color.colorTextSecondary);
        int accent = ContextCompat.getColor(activity, R.color.colorAccentBlue);
        int divider = ContextCompat.getColor(activity, R.color.colorDivider);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(activity, 24), dp(activity, 22), dp(activity, 24), dp(activity, 18));
        box.setBackground(roundBg(surface, dp(activity, 28), divider));
        TextView title = new TextView(activity);
        title.setText("Sign in to ABEARC");
        title.setTextColor(primary);
        title.setTextSize(20f);
        title.setGravity(Gravity.START);
        TextView help = new TextView(activity);
        help.setText("Scan the QR from ABEARC Settings, or sign in manually.");
        help.setTextColor(secondary);
        help.setPadding(0, dp(activity, 6), 0, dp(activity, 12));
        EditText server = input(activity, "ABEARC server URL, e.g. http://192.168.1.10:3000", prefs.getString(KEY_SERVER, ""));
        EditText username = input(activity, "Username", prefs.getString(KEY_USERNAME, ""));
        EditText password = input(activity, "Password", "");
        password.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        styleInput(activity, server, surfaceVariant, primary, secondary, divider);
        styleInput(activity, username, surfaceVariant, primary, secondary, divider);
        styleInput(activity, password, surfaceVariant, primary, secondary, divider);
        box.addView(title); box.addView(help); box.addView(server); box.addView(username); box.addView(password);
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(activity, 6), 0, 0);
        Button scan = actionButton(activity, "Scan QR", surfaceVariant, accent);
        Button cancel = actionButton(activity, "Cancel", surfaceVariant, primary);
        Button signIn = actionButton(activity, "Sign In", accent, 0xffffffff);
        actions.addView(scan, actionLp(activity, 0));
        actions.addView(cancel, actionLp(activity, 8));
        actions.addView(signIn, actionLp(activity, 8));
        box.addView(actions);
        final AlertDialog[] dialogRef = new AlertDialog[1];
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setView(box)
                .create();
        dialogRef[0] = dialog;
        scan.setOnClickListener(btn -> {
            dialogRef[0].dismiss();
            activity.startActivity(new Intent(activity, QrLoginActivity.class));
        });
        cancel.setOnClickListener(btn -> {
            dialogRef[0].dismiss();
            done.run(false);
        });
        signIn.setOnClickListener(btn -> {
            String baseUrl = cleanServer(server.getText().toString());
            String user = username.getText().toString().trim();
            String pass = password.getText().toString();
            if (baseUrl.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                toast(activity, "Server URL, username, and password are required.");
                return;
            }
            signIn.setEnabled(false);
            EXECUTOR.execute(() -> {
                try {
                    String token = login(baseUrl, user, pass);
                    prefs.edit()
                            .putString(KEY_SERVER, baseUrl)
                            .putString(KEY_USERNAME, user)
                            .putString(KEY_PASSWORD, pass)
                            .putString(KEY_TOKEN, token)
                            .commit();
                    activity.runOnUiThread(() -> { dialogRef[0].dismiss(); done.run(true); });
                } catch (Exception e) {
                    activity.runOnUiThread(() -> {
                        signIn.setEnabled(true);
                        toast(activity, e.getMessage() == null ? "Sign in failed." : e.getMessage());
                    });
                }
            });
        });
        DialogUi.show(dialog);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(activity.getResources().getDisplayMetrics().widthPixels - dp(activity, 32), -2);
        }
    }

    public static void linkFromQr(Context context, String raw) throws Exception {
        JSONObject json = new JSONObject(raw == null ? "" : raw.trim());
        String kind = json.optString("type", json.optString("kind", "")).toLowerCase(Locale.US);
        if (!kind.isEmpty() && !kind.contains("abearc")) throw new IOException("This is not an ABEARC QR login code.");
        String baseUrl = cleanServer(first(json, "server_url", "server", "base_url", "url"));
        String token = first(json, "token", "auth_token");
        String username = first(json, "username", "user");
        String qrToken = first(json, "qr_token", "qrToken");
        if (baseUrl.isEmpty()) throw new IOException("Invalid ABEARC QR login code.");
        if (token.isEmpty() && !qrToken.isEmpty()) {
            JSONObject exchanged = new AbeArcClient().exchangeQrToken(baseUrl, qrToken);
            token = exchanged.optString("token", "");
            username = exchanged.optJSONObject("user") == null ? username : exchanged.optJSONObject("user").optString("username", username);
        } else if (token.isEmpty()) {
            String password = first(json, "password", "pass");
            if (username.isEmpty() || password.isEmpty()) throw new IOException("Invalid ABEARC QR login code.");
            token = new AbeArcClient().login(baseUrl, username, password);
        }
        if (token.isEmpty()) throw new IOException("Invalid ABEARC QR login code.");
        prefs(context).edit()
                .putString(KEY_SERVER, baseUrl)
                .putString(KEY_USERNAME, username)
                .remove(KEY_PASSWORD)
                .putString(KEY_TOKEN, token)
                .commit();
    }

    public static String exchangeQrLogin(Context context, String serverUrl, String qrToken) throws Exception {
        String baseUrl = cleanServer(serverUrl);
        String tokenValue = String.valueOf(qrToken == null ? "" : qrToken).trim();
        if (baseUrl.isEmpty() || tokenValue.isEmpty()) {
            throw new IOException("Invalid ABEARC QR login code.");
        }
        JSONObject exchanged = new AbeArcClient().exchangeQrToken(baseUrl, tokenValue);
        String token = exchanged.optString("token", "");
        JSONObject user = exchanged.optJSONObject("user");
        String username = user == null ? "" : user.optString("username", "");
        if (token.isEmpty()) throw new IOException("QR login code is invalid or expired.");
        prefs(context).edit()
                .putString(KEY_SERVER, baseUrl)
                .putString(KEY_USERNAME, username)
                .remove(KEY_PASSWORD)
                .putString(KEY_TOKEN, token)
                .commit();
        return username;
    }

    private JSONObject exchangeQrToken(String baseUrl, String qrToken) throws Exception {
        JSONObject body = new JSONObject().put("qr_token", qrToken);
        Request request = new Request.Builder()
                .url(baseUrl + "/api/auth/mobile-qr/exchange")
                .post(RequestBody.create(body.toString(), MediaType.parse("application/json; charset=utf-8")))
                .build();
        try (Response response = HTTP.newCall(request).execute()) {
            String text = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) throw new IOException("QR login code is invalid or expired.");
            return new JSONObject(text);
        }
    }

    private String login(String baseUrl, String username, String password) throws Exception {
        JSONObject body = new JSONObject().put("username", username).put("password", password);
        Request request = new Request.Builder()
                .url(baseUrl + "/api/auth/login")
                .header("X-ABEARC-Client", "GeoCamera")
                .post(RequestBody.create(body.toString(), MediaType.parse("application/json; charset=utf-8")))
                .build();
        try (Response response = HTTP.newCall(request).execute()) {
            String text = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) throw new IOException("Sign in failed. Check username, password, or server URL.");
            String token = new JSONObject(text).optString("token", "");
            if (token.isEmpty()) throw new IOException("Sign in failed: missing token.");
            return token;
        }
    }

    private void upload(
            Activity activity,
            List<PhotoItem> photos,
            UploadDestination destination,
            boolean retried,
            UploadDone uploadDone) {
        cancelled = false;
        boolean mapUpload = destination == UploadDestination.ABEARC_MAP;
        String destinationName = mapUpload ? "Geotag Map" : "My Drive";
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(activity, 20), dp(activity, 8), dp(activity, 20), 0);
        TextView status = new TextView(activity);
        status.setGravity(Gravity.CENTER);
        ProgressBar progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(photos.size());
        box.addView(status); box.addView(progress);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Send to " + destinationName)
                .setView(box)
                .setNegativeButton("Cancel", (d, w) -> { cancelled = true; if (activeCall != null) activeCall.cancel(); })
                .create();
        boolean keepScreenOnWasSet = (activity.getWindow().getAttributes().flags
                & android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0;
        if (!keepScreenOnWasSet) {
            activity.getWindow().addFlags(
                    android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        DialogUi.showBlockingProgress(dialog);
        EXECUTOR.execute(() -> {
            int sent = 0;
            int skipped = 0;
            int unstampedSkipped = 0;
            Exception failure = null;
            List<PhotoItem> uploadedPhotos = new ArrayList<>();
            activity.runOnUiThread(() -> status.setText("Preparing " + destinationName + " upload..."));
            List<PhotoItem> uploadPhotos = new ArrayList<>();
            for (PhotoItem photo : photos) {
                String imageDescription = mapUpload
                        ? GeoUtils.readImageDescription(activity, photo.uri)
                        : null;
                double[] latitudeLongitude = mapUpload
                        ? GeoUtils.readLatLon(activity, photo.uri)
                        : null;
                if (!mapUpload || AbeArcUploadEligibility.canUpload(
                        photo.name,
                        imageDescription,
                        photo.path,
                        latitudeLongitude)) {
                    uploadPhotos.add(photo);
                } else {
                    unstampedSkipped++;
                }
            }
            int eligibleCount = uploadPhotos.size();
            activity.runOnUiThread(() -> progress.setMax(Math.max(1, eligibleCount)));
            for (int i = 0; failure == null && i < uploadPhotos.size() && !cancelled; i++) {
                int shown = i + 1;
                activity.runOnUiThread(() -> { status.setText("Uploading " + shown + " of " + uploadPhotos.size()); progress.setProgress(shown - 1); });
                try {
                    PhotoItem photo = uploadPhotos.get(i);
                    if (uploadOne(activity, photo, destination)) skipped++;
                    else {
                        sent++;
                        uploadedPhotos.add(photo);
                    }
                    int done = sent + skipped;
                    activity.runOnUiThread(() -> progress.setProgress(done));
                } catch (ExpiredToken e) {
                    failure = e;
                    break;
                } catch (Exception e) {
                    failure = e;
                    break;
                }
            }
            int uploaded = sent;
            int skippedFinal = skipped;
            int unstampedSkippedFinal = unstampedSkipped;
            Exception error = failure;
            List<PhotoItem> uploadedPhotosFinal = new ArrayList<>(uploadedPhotos);
            activity.runOnUiThread(() -> {
                if (!keepScreenOnWasSet) {
                    activity.getWindow().clearFlags(
                            android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                }
                dialog.dismiss();
                if (!uploadedPhotosFinal.isEmpty() && uploadDone != null) {
                    uploadDone.run(uploadedPhotosFinal);
                }
                if (cancelled) {
                    toast(activity, "Upload cancelled.");
                } else if (error == null) {
                    showUploadResult(activity, destination, uploaded,
                            skippedFinal, unstampedSkippedFinal);
                } else if (error instanceof ExpiredToken && !retried) {
                    showSignInDialog(activity, ok -> {
                        if (ok) upload(activity, photos, destination, true, uploadDone);
                    });
                } else {
                    showRetry(
                            activity,
                            error.getMessage() == null
                                    ? "Upload failed. Check connection or ABEARC server URL."
                                    : error.getMessage(),
                            photos,
                            destination,
                            uploadDone);
                }
            });
        });
    }

    private static void showUploadResult(
            Activity activity,
            UploadDestination destination,
            int uploaded,
            int existingSkipped,
            int unstampedSkipped) {
        DialogUi.show(new AlertDialog.Builder(activity)
                .setTitle(uploaded > 0 ? "Photos sent" : "Send complete")
                .setMessage(uploadResultMessage(
                        destination, uploaded, existingSkipped, unstampedSkipped))
                .setPositiveButton("OK", null)
                .create());
    }

    private static String uploadResultMessage(
            UploadDestination destination,
            int uploaded,
            int existingSkipped,
            int unstampedSkipped) {
        String destinationName = destination == UploadDestination.ABEARC_MAP
                ? "Geotag Map"
                : "My Drive";
        if (uploaded == 0 && existingSkipped > 0 && unstampedSkipped == 0) {
            return "All selected photos already exist in " + destinationName + ".";
        }
        if (uploaded == 0 && unstampedSkipped > 0 && existingSkipped == 0) {
            return "No photos sent. Skipped " + unstampedSkipped
                    + " photo(s) without an ABEDGEOCAM image stamp.";
        }
        String result = uploaded == 1
                ? "1 photo was sent to " + destinationName + "."
                : uploaded + " photos were sent to " + destinationName + ".";
        if (unstampedSkipped > 0) {
            result += " Skipped " + unstampedSkipped + " without an image stamp.";
        }
        if (existingSkipped > 0) {
            result += " Skipped " + existingSkipped + " existing.";
        }
        return result;
    }

    private void checkUpdate(Activity activity) {
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("GeoCamera Update")
                .setMessage("Checking ABEARC for the latest app version...")
                .setNegativeButton("Cancel", (d, w) -> { cancelled = true; if (activeCall != null) activeCall.cancel(); })
                .create();
        cancelled = false;
        DialogUi.showBlockingProgress(dialog);
        EXECUTOR.execute(() -> {
            try {
                JSONObject latest = latestUpdate(activity);
                long current = currentVersionCode(activity);
                long available = latest.optLong("version_code", 0);
                activity.runOnUiThread(() -> {
                    dialog.dismiss();
                    if (!latest.optBoolean("available") || available <= current) {
                        toast(activity, "GeoCamera is already up to date.");
                        return;
                    }
                    DialogUi.show(new AlertDialog.Builder(activity)
                            .setTitle("Update Available")
                            .setMessage("Version " + latest.optString("version", "") + " is available. Install update now?")
                            .setPositiveButton("Update", (d, w) -> downloadUpdate(activity))
                            .setNegativeButton("Later", null)
                            .create());
                });
            } catch (ExpiredToken e) {
                activity.runOnUiThread(() -> {
                    dialog.dismiss();
                    showSignInDialog(activity, ok -> { if (ok) checkUpdate(activity); });
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> {
                    dialog.dismiss();
                    toast(activity, e.getMessage() == null ? "Update check failed." : e.getMessage());
                });
            }
        });
    }

    private JSONObject latestUpdate(Context context) throws Exception {
        SharedPreferences prefs = prefs(context);
        Request request = new Request.Builder()
                .url(prefs.getString(KEY_SERVER, "") + "/api/mobile/geocam/latest")
                .header("Authorization", "Bearer " + prefs.getString(KEY_TOKEN, ""))
                .get()
                .build();
        try (Response response = executeAuthorized(context, request)) {
            String text = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) throw new IOException("Update check failed.");
            return new JSONObject(text);
        }
    }

    private void downloadUpdate(Activity activity) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(activity, 20), dp(activity, 8), dp(activity, 20), 0);
        TextView status = new TextView(activity);
        status.setGravity(Gravity.CENTER);
        status.setText("Starting download...");
        ProgressBar progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setMax(1000);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        progressParams.setMargins(0, dp(activity, 10), 0, 0);
        box.addView(status);
        box.addView(progress, progressParams);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Downloading Update")
                .setView(box)
                .setNegativeButton("Cancel", (d, w) -> { cancelled = true; if (activeCall != null) activeCall.cancel(); })
                .create();
        cancelled = false;
        DialogUi.showBlockingProgress(dialog);
        EXECUTOR.execute(() -> {
            try {
                File apk = downloadLatestApk(activity, (downloaded, total) -> activity.runOnUiThread(() -> {
                    if (activity.isFinishing()
                            || (Build.VERSION.SDK_INT >= 17 && activity.isDestroyed())) return;
                    if (total > 0L) {
                        int percentProgress = (int) Math.min(1000L, Math.max(0L, downloaded * 1000L / total));
                        int percent = (int) Math.min(100L, Math.max(0L, downloaded * 100L / total));
                        progress.setIndeterminate(false);
                        progress.setProgress(percentProgress);
                        status.setText(String.format(Locale.US, "%s of %s (%d%%)",
                                formatBytes(downloaded), formatBytes(total), percent));
                    } else {
                        progress.setIndeterminate(true);
                        status.setText("Downloaded " + formatBytes(downloaded));
                    }
                }));
                activity.runOnUiThread(() -> {
                    dialog.dismiss();
                    installApk(activity, apk);
                });
            } catch (Exception e) {
                activity.runOnUiThread(() -> {
                    dialog.dismiss();
                    toast(activity, e.getMessage() == null ? "Update download failed." : e.getMessage());
                });
            }
        });
    }

    private File downloadLatestApk(Context context, DownloadProgress progressListener) throws Exception {
        SharedPreferences prefs = prefs(context);
        Request request = new Request.Builder()
                .url(prefs.getString(KEY_SERVER, "") + "/api/mobile/geocam/latest/download")
                .header("Authorization", "Bearer " + prefs.getString(KEY_TOKEN, ""))
                .get()
                .build();
        try (Response response = executeAuthorized(context, request)) {
            if (!response.isSuccessful() || response.body() == null) throw new IOException("Update download failed.");
            long totalBytes = response.body().contentLength();
            File out = new File(context.getCacheDir(), "DavaoCityGeoCamera-update.apk");
            try (InputStream in = response.body().byteStream(); FileOutputStream file = new FileOutputStream(out)) {
                byte[] buf = new byte[128 * 1024];
                int read;
                long downloadedBytes = 0L;
                long lastUiUpdateAt = 0L;
                while ((read = in.read(buf)) != -1) {
                    if (cancelled) throw new IOException("Update download cancelled.");
                    file.write(buf, 0, read);
                    downloadedBytes += read;
                    long now = System.currentTimeMillis();
                    if (progressListener != null
                            && (now - lastUiUpdateAt >= 200L
                            || (totalBytes > 0L && downloadedBytes >= totalBytes))) {
                        lastUiUpdateAt = now;
                        progressListener.onProgress(downloadedBytes, totalBytes);
                    }
                }
                if (progressListener != null) progressListener.onProgress(downloadedBytes, totalBytes);
            }
            return out;
        }
    }

    private static String formatBytes(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f));
        }
        if (bytes >= 1024L) {
            return String.format(Locale.US, "%.0f KB", bytes / 1024f);
        }
        return bytes + " B";
    }

    private static void installApk(Activity activity, File apk) {
        Uri uri = androidx.core.content.FileProvider.getUriForFile(activity, activity.getPackageName() + ".fileprovider", apk);
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        activity.startActivity(intent);
    }

    private Set<String> existingGeoCamNames(Context context) throws Exception {
        SharedPreferences prefs = prefs(context);
        Request request = new Request.Builder()
                .url(prefs.getString(KEY_SERVER, "") + "/api/mobile/geocam/existing")
                .header("Authorization", "Bearer " + prefs.getString(KEY_TOKEN, ""))
                .get()
                .build();
        try (Response response = executeAuthorized(context, request)) {
            if (!response.isSuccessful()) return new HashSet<>();
            String text = response.body() == null ? "" : response.body().string();
            JSONArray names = new JSONObject(text).optJSONArray("names");
            Set<String> out = new HashSet<>();
            if (names != null) for (int i = 0; i < names.length(); i++) out.add(normalizeName(names.optString(i)));
            return out;
        }
    }

    private boolean uploadOne(
            Context context,
            PhotoItem item,
            UploadDestination destination) throws Exception {
        if (destination == UploadDestination.MY_DRIVE) {
            return uploadMyDriveOne(context, item);
        }
        return uploadMapOne(context, item);
    }

    private boolean uploadMapOne(Context context, PhotoItem item) throws Exception {
        SharedPreferences prefs = prefs(context);
        String baseUrl = prefs.getString(KEY_SERVER, "");
        String token = prefs.getString(KEY_TOKEN, "");
        String desc = GeoUtils.readImageDescription(context, item.uri);
        double[] latLon = GeoUtils.readLatLon(context, item.uri);
        FolderParts folder = folderParts(item);
        enrichAdminParts(context, folder, latLon, desc);
        String uploadStampText = stampTextWithAdmin(desc, folder);
        MultipartBody.Builder body = new MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("client_capture_id", clientCaptureId(item))
                .addFormDataPart("captured_at", isoDate(item.dateTaken))
                .addFormDataPart("district", folder.district)
                .addFormDataPart("barangay", folder.barangay)
                .addFormDataPart("category", folder.category)
                .addFormDataPart("location_description", item.path == null ? "" : item.path)
                .addFormDataPart("stamp_text", uploadStampText)
                .addFormDataPart("remarks", defaultUploadRemarks(prefs.getString(KEY_USERNAME, "")))
                .addFormDataPart("photo", item.name == null ? "abedgeocam.jpg" : item.name, streamBody(context, item.uri, item.name));
        if (latLon != null) {
            body.addFormDataPart("latitude", String.valueOf(latLon[0]));
            body.addFormDataPart("longitude", String.valueOf(latLon[1]));
        }
        addField(body, "accuracy_m", numericText(extract(desc, "Accuracy:", "Elevation:", "Bearing:", "Facing Zoning:", "Zoning:")));
        addField(body, "altitude_m", numericText(extract(desc, "Elevation:", "Accuracy:", "Bearing:", "Facing Zoning:", "Zoning:")));
        addField(body, "bearing_deg", numericText(extract(desc, "Bearing:", "Facing Zoning:", "Zoning:")));
        ZoningMetadata zoningMetadata = ZoningMetadata.parse(desc);
        addField(body, "zoning", zoningMetadata.facingZoning.isEmpty()
                ? zoningMetadata.zoning : zoningMetadata.facingZoning);
        addField(body, "facing_zoning", zoningMetadata.facingZoning);
        addField(body, "location_zoning", zoningMetadata.locationZoning);
        Request request = new Request.Builder()
                .url(baseUrl + "/api/mobile/map-media/upload")
                .header("Authorization", "Bearer " + token)
                .post(body.build())
                .build();
        try (Response response = executeAuthorized(context, request)) {
            String text = response.body() == null ? "" : response.body().string();
            if (response.code() == 403) throw new IOException("Your ABEARC account does not have permission to upload to Geotag Map.");
            if (!response.isSuccessful()) throw new IOException(serverUploadError(response.code(), text));
            if (!text.trim().isEmpty()) return new JSONObject(text).optBoolean("duplicate", false);
            return false;
        } catch (IOException e) {
            if (cancelled) throw e;
            if (e instanceof ExpiredToken) throw e;
            if (e.getMessage() != null && e.getMessage().startsWith("Geotag Map upload failed")) throw e;
            throw new IOException("Upload failed. Check connection or ABEARC server URL. " + (e.getMessage() == null ? "" : e.getMessage()));
        }
    }

    private boolean uploadMyDriveOne(Context context, PhotoItem item) throws Exception {
        SharedPreferences prefs = prefs(context);
        String baseUrl = prefs.getString(KEY_SERVER, "");
        String token = prefs.getString(KEY_TOKEN, "");
        String desc = GeoUtils.readImageDescription(context, item.uri);
        double[] latLon = GeoUtils.readLatLon(context, item.uri);
        FolderParts folder = folderParts(item);
        enrichAdminParts(context, folder, latLon, desc);
        String uploadStampText = stampTextWithAdmin(desc, folder);
        MultipartBody.Builder body = new MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("captured_at", isoDate(item.dateTaken))
                .addFormDataPart("district", folder.district)
                .addFormDataPart("barangay", folder.barangay)
                .addFormDataPart("category", folder.category)
                .addFormDataPart("date_folder", folder.date)
                .addFormDataPart("abedgeocam_path", item.path == null ? "" : item.path)
                .addFormDataPart("stamp_text", uploadStampText)
                .addFormDataPart("tags", TAGS)
                .addFormDataPart("skip_existing", "true")
                .addFormDataPart(
                        "files",
                        item.name == null ? "abedgeocam.jpg" : item.name,
                        streamBody(context, item.uri, item.name));
        if (latLon != null) {
            body.addFormDataPart("latitude", String.valueOf(latLon[0]));
            body.addFormDataPart("longitude", String.valueOf(latLon[1]));
        }
        addField(body, "accuracy", numericText(extract(
                desc, "Accuracy:", "Elevation:", "Bearing:", "Facing Zoning:", "Zoning:")));
        addField(body, "bearing", numericText(extract(
                desc, "Bearing:", "Facing Zoning:", "Zoning:")));
        ZoningMetadata zoningMetadata = ZoningMetadata.parse(desc);
        addField(body, "zoning", zoningMetadata.facingZoning.isEmpty()
                ? zoningMetadata.zoning : zoningMetadata.facingZoning);
        Request request = new Request.Builder()
                .url(baseUrl + "/api/mobile/geocam/upload")
                .header("Authorization", "Bearer " + token)
                .post(body.build())
                .build();
        try (Response response = executeAuthorized(context, request)) {
            String text = response.body() == null ? "" : response.body().string();
            if (response.code() == 403) {
                throw new IOException(
                        "Your ABEARC account does not have permission to upload to My Drive.");
            }
            if (!response.isSuccessful()) {
                throw new IOException(driveUploadError(response.code(), text));
            }
            return !text.trim().isEmpty()
                    && new JSONObject(text).optInt("skipped", 0) > 0;
        } catch (IOException e) {
            if (cancelled) throw e;
            if (e instanceof ExpiredToken) throw e;
            if (e.getMessage() != null
                    && e.getMessage().startsWith("My Drive upload failed")) throw e;
            throw new IOException(
                    "Upload failed. Check connection or ABEARC server URL. "
                            + (e.getMessage() == null ? "" : e.getMessage()));
        }
    }

    private Response executeAuthorized(Context context, Request request) throws Exception {
        activeCall = HTTP.newCall(request);
        Response response = activeCall.execute();
        if (response.code() != 401) return response;
        response.close();
        if (!renewTokenIfPossible(context)) throw new ExpiredToken();
        Request retry = request.newBuilder()
                .header("Authorization", "Bearer " + prefs(context).getString(KEY_TOKEN, ""))
                .build();
        activeCall = HTTP.newCall(retry);
        response = activeCall.execute();
        if (response.code() == 401) {
            response.close();
            throw new ExpiredToken();
        }
        return response;
    }

    private boolean renewTokenIfPossible(Context context) {
        SharedPreferences prefs = prefs(context);
        String baseUrl = prefs.getString(KEY_SERVER, "");
        String username = prefs.getString(KEY_USERNAME, "");
        String password = prefs.getString(KEY_PASSWORD, "");
        if (baseUrl.isEmpty() || username.isEmpty() || password.isEmpty()) return false;
        try {
            String token = login(baseUrl, username, password);
            prefs.edit().putString(KEY_TOKEN, token).commit();
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static RequestBody streamBody(Context context, Uri uri, String name) {
        return new RequestBody() {
            @Override public MediaType contentType() { return MediaType.parse(mimeType(name)); }
            @Override public void writeTo(okio.BufferedSink sink) throws IOException {
                try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new IOException("Cannot open photo.");
                    byte[] buf = new byte[128 * 1024];
                    int read;
                    while ((read = in.read(buf)) != -1) sink.write(buf, 0, read);
                }
            }
        };
    }

    private static String mimeType(String name) {
        String lower = String.valueOf(name == null ? "" : name).toLowerCase(Locale.US);
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".webp")) return "image/webp";
        return "image/jpeg";
    }

    private static String serverUploadError(int code, String bodyText) {
        String detail = "";
        try {
            JSONObject json = new JSONObject(String.valueOf(bodyText == null ? "" : bodyText));
            detail = first(json, "error", "message", "code");
        } catch (Exception ignored) {
            detail = String.valueOf(bodyText == null ? "" : bodyText).trim();
        }
        if (detail.length() > 220) detail = detail.substring(0, 220);
        if (detail.isEmpty()) detail = "Check connection, ABEARC server URL, login token, and Map upload permission.";
        return "Geotag Map upload failed (" + code + "): " + detail;
    }

    private static String driveUploadError(int code, String bodyText) {
        String detail = "";
        try {
            JSONObject json = new JSONObject(String.valueOf(bodyText == null ? "" : bodyText));
            JSONArray errors = json.optJSONArray("errors");
            detail = errors != null && errors.length() > 0
                    ? errors.optString(0)
                    : first(json, "error", "message", "code");
        } catch (Exception ignored) {
            detail = String.valueOf(bodyText == null ? "" : bodyText).trim();
        }
        if (detail.length() > 220) detail = detail.substring(0, 220);
        if (detail.isEmpty()) {
            detail = "Check connection, ABEARC server URL, login token, and My Drive upload permission.";
        }
        return "My Drive upload failed (" + code + "): " + detail;
    }

    private static String defaultUploadRemarks(String username) {
        String user = String.valueOf(username == null ? "" : username).trim();
        return "ABEDGEOCAM Android camera uploaded by " + (user.isEmpty() ? "user" : user) + ".";
    }

    public static String folderLabel(PhotoItem item) {
        FolderParts p = folderParts(item);
        return p.district + " / " + p.barangay + " / " + p.category + " / " + p.date;
    }

    private static FolderParts folderParts(PhotoItem item) {
        String raw = item == null || item.path == null ? "" : item.path.replace('\\', '/');
        String lower = raw.toLowerCase(Locale.US);
        String tail = "";
        int at = lower.indexOf("/dcim/abed/");
        if (at >= 0) tail = raw.substring(at + "/dcim/abed/".length());
        else if (lower.startsWith("dcim/abed/")) tail = raw.substring("dcim/abed/".length());
        else if (lower.startsWith("abed/")) tail = raw.substring("abed/".length());
        String[] bits = tail.split("/");
        FolderParts p = new FolderParts();
        String fallbackDate = GeoUtils.dateFolder(
                item == null ? System.currentTimeMillis() : item.dateTaken);
        if (bits.length >= 4) {
            p.district = cleanPart(bits[0], AdminBoundaryLookup.UNKNOWN_DISTRICT);
            p.barangay = cleanPart(bits[1], AdminBoundaryLookup.UNKNOWN_BARANGAY);
            p.category = cleanPart(bits[2], "Default");
            p.date = cleanPart(bits[3], fallbackDate);
        } else {
            // GeoCam versions before the administrative folders used
            // DCIM/ABED/date/category (and a few builds used category/date).
            // Never reinterpret those two fields as district and barangay.
            p.district = AdminBoundaryLookup.UNKNOWN_DISTRICT;
            p.barangay = AdminBoundaryLookup.UNKNOWN_BARANGAY;
            if (bits.length >= 2 && isDateFolder(bits[0])) {
                p.date = cleanPart(bits[0], fallbackDate);
                p.category = cleanPart(bits[1], "Default");
            } else if (bits.length >= 2 && isDateFolder(bits[1])) {
                p.category = cleanPart(bits[0], "Default");
                p.date = cleanPart(bits[1], fallbackDate);
            } else {
                p.category = cleanPart(bits.length > 0 ? bits[0] : "", "Default");
                p.date = fallbackDate;
            }
        }
        return p;
    }

    private static boolean isDateFolder(String value) {
        return String.valueOf(value == null ? "" : value).trim()
                .matches("\\d{4}[-_.]\\d{1,2}[-_.]\\d{1,2}");
    }

    private static void enrichAdminParts(
            Context context, FolderParts folder, double[] latLon, String stampText) {
        String stampedBarangay = extractLineValue(stampText, "Barangay:");
        String stampedDistrict = extractLineValue(stampText, "District:");
        if (!stampedBarangay.isEmpty()) folder.barangay = stampedBarangay;
        if (!stampedDistrict.isEmpty()) folder.district = stampedDistrict;
        if (latLon == null) return;
        AdminBoundaryLookup.Result admin =
                AdminBoundaryLookup.lookup(context, latLon[0], latLon[1]);
        if (admin.foundBoundary || admin.outsideDavaoCity) {
            folder.barangay = admin.barangayFolderName();
            folder.district = admin.districtFolderName();
        }
    }

    private static String stampTextWithAdmin(String stampText, FolderParts folder) {
        String text = stampText == null ? "" : stampText.trim();
        StringBuilder out = new StringBuilder(text);
        if (extractLineValue(text, "Barangay:").isEmpty()) {
            if (out.length() > 0) out.append('\n');
            out.append("Barangay: ").append(folder.barangay);
        }
        if (extractLineValue(text, "District:").isEmpty()) {
            if (out.length() > 0) out.append('\n');
            out.append("District: ").append(folder.district);
        }
        return out.toString();
    }

    private static String extractLineValue(String text, String label) {
        if (text == null || label == null) return "";
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.regionMatches(true, 0, label, 0, label.length())) {
                return line.substring(label.length()).trim();
            }
        }
        return "";
    }

    private static String cleanPart(String value, String fallback) {
        String out = String.valueOf(value == null ? "" : value).trim();
        return out.isEmpty() ? fallback : out;
    }

    private static void showRetry(
            Activity activity,
            String message,
            List<PhotoItem> photos,
            UploadDestination destination,
            UploadDone uploadDone) {
        DialogUi.show(new AlertDialog.Builder(activity)
                .setTitle("Send to ABEARC failed")
                .setMessage(message)
                .setPositiveButton("Retry", (d, w) -> sendTo(
                        activity, photos, destination, uploadDone))
                .setNegativeButton("Cancel", null)
                .create());
    }

    private static EditText input(Context context, String hint, String text) {
        EditText input = new EditText(context);
        input.setHint(hint);
        input.setSingleLine(true);
        input.setText(text == null ? "" : text);
        return input;
    }

    private static void styleInput(Context context, EditText input, int bg, int text, int hint, int stroke) {
        input.setTextColor(text);
        input.setHintTextColor(hint);
        input.setSingleLine(true);
        input.setTextSize(15f);
        input.setPadding(dp(context, 14), 0, dp(context, 14), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(context, 48));
        lp.setMargins(0, 0, 0, dp(context, 10));
        input.setLayoutParams(lp);
        input.setBackground(roundBg(bg, dp(context, 16), stroke));
    }

    private static Button actionButton(Context context, String text, int bg, int fg) {
        Button button = new Button(context);
        button.setText(text);
        button.setTextColor(fg);
        button.setTextSize(14f);
        button.setAllCaps(false);
        button.setBackground(roundBg(bg, dp(context, 16), bg));
        return button;
    }

    private static LinearLayout.LayoutParams actionLp(Context context, int startMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(context, 46), 1f);
        lp.setMargins(dp(context, startMargin), 0, 0, 0);
        return lp;
    }

    private static GradientDrawable roundBg(int color, int radius, int strokeColor) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(radius);
        bg.setStroke(1, strokeColor);
        return bg;
    }

    private static SharedPreferences prefs(Context context) {
        try {
            MasterKey key = new MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
            return EncryptedSharedPreferences.create(context, PREFS, key,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
        } catch (Exception e) {
            return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        }
    }

    private static void addField(MultipartBody.Builder body, String name, String value) {
        if (value != null && !value.trim().isEmpty()) body.addFormDataPart(name, value.trim());
    }

    private static String extract(String text, String label, String... nextLabels) {
        if (text == null) return "";
        int start = text.indexOf(label);
        if (start < 0) return "";
        start += label.length();
        int end = text.length();
        for (String next : nextLabels) {
            int at = text.indexOf(next, start);
            if (at >= 0) end = Math.min(end, at);
        }
        return text.substring(start, end).replace('\n', ' ').trim();
    }

    private static String cleanServer(String value) {
        String v = String.valueOf(value == null ? "" : value).trim();
        while (v.endsWith("/")) v = v.substring(0, v.length() - 1);
        return v;
    }

    private static String first(JSONObject json, String... keys) {
        for (String key : keys) {
            String value = json.optString(key, "").trim();
            if (!value.isEmpty()) return value;
        }
        return "";
    }

    private static String normalizeName(String name) {
        return String.valueOf(name == null ? "" : name).trim().toLowerCase(Locale.US);
    }

    private static String numericText(String value) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("[-+]?\\d+(?:\\.\\d+)?")
                .matcher(String.valueOf(value == null ? "" : value));
        return matcher.find() ? matcher.group() : "";
    }

    private static String clientCaptureId(PhotoItem item) {
        String seed = String.valueOf(item == null ? "" : item.uri) + "|" + String.valueOf(item == null ? "" : item.name) + "|" + (item == null ? 0L : item.dateTaken);
        CRC32 crc = new CRC32();
        crc.update(seed.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        long millis = item == null || item.dateTaken <= 0L ? System.currentTimeMillis() : item.dateTaken;
        SimpleDateFormat fmt = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("Asia/Manila"));
        return "geocam-" + fmt.format(new Date(millis)) + "-" + Long.toHexString(crc.getValue());
    }

    private static String isoDate(long millis) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        return fmt.format(new Date(millis > 0 ? millis : System.currentTimeMillis()));
    }

    private static long currentVersionCode(Context context) throws Exception {
        PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    private static int dp(Context c, int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    private static void toast(Activity a, String message) { Toast.makeText(a, message, Toast.LENGTH_LONG).show(); }
    private static class ExpiredToken extends IOException {}
    private static class FolderParts {
        String district;
        String barangay;
        String category;
        String date;
    }
}
