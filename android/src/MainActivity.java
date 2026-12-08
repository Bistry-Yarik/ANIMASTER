package com.animaster.studio;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.MimeTypeMap;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Collections;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final String APP_URL = "https://ams.local/index.html";
    private static final int CHOOSE_FILE = 1;
    private WebView editor;
    private ValueCallback<Uri[]> fileResult;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        editor = new WebView(this);
        editor.getSettings().setJavaScriptEnabled(true);
        editor.getSettings().setDomStorageEnabled(true);
        editor.getSettings().setAllowFileAccess(false);
        editor.getSettings().setAllowContentAccess(false);
        editor.getSettings().setMediaPlaybackRequiresUserGesture(false);
        editor.addJavascriptInterface(new Downloads(), "amsAndroid");
        editor.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !APP_URL.equals(request.getUrl().toString());
            }
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (APP_URL.equals(request.getUrl().toString())) {
                    try {
                        return new WebResourceResponse("text/html", "UTF-8", getAssets().open("index.html"));
                    } catch (IOException error) {
                        return blocked(404, "Not found");
                    }
                }
                return blocked(403, "Forbidden");
            }
        });
        editor.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                    FileChooserParams params) {
                if (fileResult != null) fileResult.onReceiveValue(null);
                fileResult = callback;
                try {
                    startActivityForResult(params.createIntent(), CHOOSE_FILE);
                } catch (Exception error) {
                    fileResult = null;
                    callback.onReceiveValue(null);
                }
                return true;
            }
        });
        setContentView(editor);
        enterFullscreen();
        editor.loadUrl(APP_URL);
    }

    private WebResourceResponse blocked(int status, String reason) {
        return new WebResourceResponse("text/plain", "UTF-8", status, reason,
                Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == CHOOSE_FILE && fileResult != null) {
            ValueCallback<Uri[]> callback = fileResult;
            fileResult = null;
            callback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data));
        }
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) enterFullscreen();
    }

    private void enterFullscreen() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    public final class Downloads {
        @JavascriptInterface
        public void save(String name, String encoded) {
            try {
                String filename = safeName(name);
                writeFile(filename, "", Base64.decode(encoded, Base64.DEFAULT));
                message("Сохранено в Загрузки/AMS: " + filename);
            } catch (Exception error) {
                message("Не удалось сохранить файл");
            }
        }

        @JavascriptInterface
        public boolean saveProject(String name, String projectId, String json) {
            if (!projectId.matches("[a-zA-Z0-9-]{1,80}")) return false;
            try {
                writeFile(safeName(name), "/Projects/" + projectId, json.getBytes(StandardCharsets.UTF_8));
                return true;
            } catch (Exception error) {
                return false;
            }
        }
    }

    private String safeName(String name) {
        return name.replaceAll("[/\\\\]", "_");
    }

    private void writeFile(String filename, String subfolder, byte[] bytes) throws IOException {
        String extension = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String mime = extension.equals("animaster") ? "application/json" :
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, filename);
        if (mime != null) values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/AMS" + subfolder);
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri entry = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (entry == null) throw new IOException("Downloads unavailable");
        boolean complete = false;
        try {
            try (OutputStream output = getContentResolver().openOutputStream(entry)) {
                if (output == null) throw new IOException("Downloads unavailable");
                output.write(bytes);
            }
            values.clear();
            values.put(MediaStore.MediaColumns.IS_PENDING, 0);
            getContentResolver().update(entry, values, null, null);
            complete = true;
        } finally {
            if (!complete) getContentResolver().delete(entry, null, null);
        }
    }

    private void message(String text) {
        runOnUiThread(() -> Toast.makeText(this, text, Toast.LENGTH_LONG).show());
    }
}
