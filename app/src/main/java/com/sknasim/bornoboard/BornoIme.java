package com.sknasim.bornoboard;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;

public class BornoIme extends InputMethodService {
    private static final String[] LETTERS = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
    private static final String[] SYMBOLS = {"1234567890", "@#$_&-+()/", "*\"':;!?^`"};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final StringBuilder buffer = new StringBuilder();
    private final ClipStore clips = new ClipStore();
    private Avro avro;
    private SharedPreferences prefs;
    private ClipboardManager clipboard;
    private LinearLayout root;

    private boolean bangla, symbols, shift, capsLock, clipPanel, plainField, passwordField;
    private long lastShiftTap;
    private Settings settings;

    private SpeechRecognizer recognizer;
    private boolean voicePanel, listening, voiceBangla;
    private String voiceStatus = "";

    private final ClipboardManager.OnPrimaryClipChangedListener clipListener = this::captureClip;

    @Override public void onCreate() {
        super.onCreate();
        try {
            avro = new Avro(getAssets().open("avro_rules.tsv"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        prefs = getSharedPreferences("borno", MODE_PRIVATE);
        bangla = prefs.getBoolean("bangla", false);
        clips.load(prefs.getString("clips", ""));
        clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        clipboard.addPrimaryClipChangedListener(clipListener);
    }

    @Override public void onDestroy() {
        stopVoice();
        clipboard.removePrimaryClipChangedListener(clipListener);
        super.onDestroy();
    }

    @Override public View onCreateInputView() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#1F2329"));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(dp(2), dp(4), dp(2), dp(4) + insets.getSystemWindowInsetBottom());
            return insets;
        });
        root.setPadding(dp(2), dp(4), dp(2), dp(4));
        render();
        return root;
    }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        buffer.setLength(0);
        int cls = info.inputType & InputType.TYPE_MASK_CLASS;
        int var = info.inputType & InputType.TYPE_MASK_VARIATION;
        passwordField = (cls == InputType.TYPE_CLASS_TEXT && (var == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
                || (cls == InputType.TYPE_CLASS_NUMBER && var == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        // Bangla conversion is switched off where it would break the input.
        plainField = passwordField || cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE
                || (cls == InputType.TYPE_CLASS_TEXT && (var == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                || var == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
                || var == InputType.TYPE_TEXT_VARIATION_URI));
        symbols = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE;
        shift = capsLock = false;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        captureClip();
        clipPanel = false;
        stopVoice();
        voicePanel = false;
        render();
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        stopVoice();
        super.onFinishInputView(finishingInput);
    }

    @Override public void onFinishInput() {
        super.onFinishInput();
        buffer.setLength(0);
    }

    @Override public void onUpdateSelection(int oldStart, int oldEnd, int newStart, int newEnd,
                                            int candStart, int candEnd) {
        super.onUpdateSelection(oldStart, oldEnd, newStart, newEnd, candStart, candEnd);
        // The cursor was moved away from the word being typed.
        if (buffer.length() > 0 && (newStart != candEnd || newEnd != candEnd)) finishWord();
    }

    // ---- typing ----

    private boolean composingBangla() { return bangla && !plainField; }

    private void type(String key) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (composingBangla()) {
            buffer.append(key);
            ic.setComposingText(avro.parse(buffer.toString()), 1);
        } else {
            ic.commitText(key, 1);
        }
        if (shift && !capsLock) {
            shift = false;
            render();
        }
    }

    private void finishWord() {
        buffer.setLength(0);
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.finishComposingText();
    }

    private void backspace() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (buffer.length() > 0) {
            buffer.setLength(buffer.length() - 1);
            if (buffer.length() > 0) ic.setComposingText(avro.parse(buffer.toString()), 1);
            else ic.commitText("", 1);
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        }
    }

    private void space() {
        finishWord();
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(" ", 1);
    }

    private void enter() {
        finishWord();
        EditorInfo info = getCurrentInputEditorInfo();
        InputConnection ic = getCurrentInputConnection();
        if (info != null && ic != null && (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) {
            int action = info.imeOptions & EditorInfo.IME_MASK_ACTION;
            if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                ic.performEditorAction(action);
                return;
            }
        }
        sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
    }

    // ---- clipboard ----

    private void captureClip() {
        ClipDescription d = clipboard.getPrimaryClipDescription();
        if (d == null) return;
        // Each copy is taken once, so deleted or expired items do not come back.
        long stamp = d.getTimestamp();
        if (stamp <= prefs.getLong("seen", 0)) return;
        PersistableBundle extras = d.getExtras();
        boolean sensitive = extras != null && extras.getBoolean("android.content.extra.IS_SENSITIVE", false);
        ClipData data = clipboard.getPrimaryClip();
        if (data == null || data.getItemCount() == 0) return;
        prefs.edit().putLong("seen", stamp).apply();
        CharSequence text = data.getItemAt(0).getText();
        // Marked as seen above, so a copy made in a password box is never picked up later.
        if (sensitive || passwordField || text == null) return;
        clips.add(text.toString(), stamp);
        saveClips();
        if (clipPanel) render();
    }

    private void saveClips() { prefs.edit().putString("clips", clips.save()).apply(); }

    // ---- views ----

    private void render() {
        if (root == null) return;
        root.removeAllViews();
        settings = new Settings(prefs);
        clips.lifetime = settings.clipHours * 60L * 60 * 1000;
        root.setBackgroundColor(settings.background());
        LinearLayout top = row(42);
        top.addView(key(clipPanel ? "⌨" : "📋", 1, v -> {
            stopVoice();
            voicePanel = false;
            finishWord();
            clipPanel = !clipPanel;
            render();
        }));
        top.addView(key(composingBangla() ? "অভ্র" : "English", 2, v -> switchLanguage()));
        top.addView(key(voicePanel ? "⌨" : "🎤", 2, v -> toggleVoice()));
        top.addView(key("⚙", 1, v -> open(SetupActivity.class)));
        root.addView(top);
        if (voicePanel) renderVoice();
        else if (clipPanel) renderClips();
        else renderKeys();
    }

    private void switchLanguage() {
        stopVoice();
        voicePanel = false;
        finishWord();
        bangla = !bangla;
        prefs.edit().putBoolean("bangla", bangla).apply();
        render();
    }

    private void renderKeys() {
        String[] rows = symbols ? SYMBOLS : LETTERS;
        if (settings.numberRow && !symbols) {
            LinearLayout numbers = row(settings.keyHeight - 8);
            for (char c : "1234567890".toCharArray()) {
                String n = String.valueOf(c);
                numbers.addView(key(composingBangla() ? String.valueOf((char) ('\u09E6' + c - '0')) : n, 1, v -> type(n)));
            }
            root.addView(numbers);
        }
        for (int r = 0; r < rows.length; r++) {
            LinearLayout line = row(settings.keyHeight);
            if (r == 1 && !symbols) line.addView(gap(0.5f));
            if (r == 2 && !symbols) {
                line.addView(key(capsLock ? "⇪" : shift ? "⬆" : "⇧", 1.5f, v -> tapShift()));
            }
            for (char c : rows[r].toCharArray()) {
                String s = String.valueOf(shift && !symbols ? Character.toUpperCase(c) : c);
                line.addView(key(s, 1, v -> type(s)));
            }
            if (r == 1 && !symbols) line.addView(gap(0.5f));
            if (r == 2) line.addView(deleteKey(1.5f));
            root.addView(line);
        }
        LinearLayout bottom = row(settings.keyHeight);
        bottom.addView(key(symbols ? "ABC" : "?123", 1.5f, v -> { symbols = !symbols; render(); }));
        TextView globe = key("🌐", 1.2f, v -> switchLanguage());
        globe.setOnLongClickListener(v -> {
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker();
            return true;
        });
        bottom.addView(globe);
        bottom.addView(key(",", 1, v -> type(",")));
        bottom.addView(key(composingBangla() ? "বাংলা" : "space", 4, v -> space()));
        bottom.addView(key(".", 1, v -> type(".")));
        bottom.addView(key("⏎", 1.5f, v -> enter()));
        root.addView(bottom);
    }

    private void tapShift() {
        long now = System.currentTimeMillis();
        if (capsLock) {
            capsLock = shift = false;
        } else if (shift && now - lastShiftTap < 400) {
            capsLock = true;
        } else {
            shift = !shift;
        }
        lastShiftTap = now;
        render();
    }

    private void renderClips() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        long now = System.currentTimeMillis();
        java.util.List<ClipStore.Item> items = clips.list(now);
        saveClips();
        if (items.isEmpty()) {
            TextView empty = key("কিছু কপি করলে এখানে থাকবে", 1, v -> { });
            list.addView(empty, new LinearLayout.LayoutParams(-1, dp(60)));
        }
        for (ClipStore.Item item : items) {
            LinearLayout line = row(52);
            TextView text = key(item.text, 6, v -> {
                InputConnection ic = getCurrentInputConnection();
                if (ic != null) ic.commitText(item.text, 1);
            });
            text.setMaxLines(2);
            text.setEllipsize(TextUtils.TruncateAt.END);
            text.setTextSize(14);
            line.addView(text);
            line.addView(key(item.pinned ? "📌" : "পিন", 1.2f, v -> {
                clips.togglePin(item, System.currentTimeMillis());
                saveClips();
                render();
            }));
            line.addView(key("✕", 1, v -> {
                clips.delete(item);
                saveClips();
                render();
            }));
            list.addView(line);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, dp(156)));
        LinearLayout bottom = row(44);
        bottom.addView(key("পিন ছাড়া সব মুছুন", 3, v -> {
            clips.clearUnpinned();
            saveClips();
            render();
        }));
        bottom.addView(deleteKey(1));
        root.addView(bottom);
    }

    private LinearLayout row(int heightDp) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(heightDp)));
        return l;
    }

    private View gap(float weight) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, -1, weight));
        return v;
    }

    private TextView key(String label, float weight, View.OnClickListener click) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(settings.text());
        t.setTextSize(label.length() > 1 ? 15 : 21);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(2), 0, dp(2), 0);
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(settings.keyColor());
        normal.setCornerRadius(dp(6));
        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(settings.pressedColor());
        pressed.setCornerRadius(dp(6));
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed}, pressed);
        bg.addState(new int[]{}, normal);
        t.setBackground(bg);
        if (click != null) {
            t.setOnClickListener(v -> {
                feedback();
                click.onClick(v);
            });
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, weight);
        p.setMargins(dp(2), dp(3), dp(2), dp(3));
        t.setLayoutParams(p);
        return t;
    }

    /** Deletes once on touch, then repeats while held. */
    private TextView deleteKey(float weight) {
        TextView t = key("⌫", weight, null);
        Runnable repeat = new Runnable() {
            @Override public void run() {
                backspace();
                handler.postDelayed(this, 60);
            }
        };
        t.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                v.setPressed(true);
                feedback();
                backspace();
                handler.postDelayed(repeat, 400);
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                v.setPressed(false);
                handler.removeCallbacks(repeat);
            }
            return true;
        });
        t.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { }
            @Override public void onViewDetachedFromWindow(View v) { handler.removeCallbacks(repeat); }
        });
        return t;
    }

    private void feedback() {
        if (settings.vibrate) {
            Vibrator vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vib != null) vib.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE));
        }
        if (settings.sound) {
            ((AudioManager) getSystemService(AUDIO_SERVICE)).playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.5f);
        }
    }

    private void open(Class<?> screen) {
        requestHideSelf(0);
        startActivity(new Intent(this, screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    // ---- voice typing ----

    private void toggleVoice() {
        if (voicePanel) {
            stopVoice();
            voicePanel = false;
            render();
            return;
        }
        if (passwordField) return;
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            open(PermissionActivity.class);
            return;
        }
        finishWord();
        voicePanel = true;
        clipPanel = false;
        voiceBangla = bangla;
        startVoice();
    }

    private void renderVoice() {
        LinearLayout languages = row(48);
        languages.addView(key(voiceBangla ? "✓ বাংলা" : "বাংলা", 1, v -> pickVoiceLanguage(true)));
        languages.addView(key(voiceBangla ? "English" : "✓ English", 1, v -> pickVoiceLanguage(false)));
        root.addView(languages);
        TextView mic = key((listening ? "⏹  " : "🎤  ") + voiceStatus, 1, v -> {
            if (listening) {
                stopVoice();
                voiceStatus = "আবার বলতে চাপুন";
                render();
            } else {
                startVoice();
            }
        });
        mic.setTextSize(18);
        LinearLayout big = row(110);
        big.addView(mic);
        root.addView(big);
        LinearLayout bottom = row(48);
        bottom.addView(key(",", 1, v -> voiceKey(",")));
        bottom.addView(key("space", 3, v -> voiceKey(" ")));
        bottom.addView(key(voiceBangla ? "।" : ".", 1, v -> voiceKey(voiceBangla ? "।" : ".")));
        bottom.addView(deleteKey(1.5f));
        bottom.addView(key("⏎", 1.5f, v -> {
            stopVoice();
            enter();
            render();
        }));
        root.addView(bottom);
    }

    private void voiceKey(String text) {
        boolean wasListening = listening;
        stopVoice();
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(text, 1);
        if (wasListening) startVoice();
    }

    private void pickVoiceLanguage(boolean banglaVoice) {
        stopVoice();
        voiceBangla = banglaVoice;
        startVoice();
    }

    private void startVoice() {
        stopVoice();
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            voiceStatus = "এই ফোনে ভয়েস সার্ভিস নেই (Google app চালু করুন)";
            render();
            return;
        }
        final SpeechRecognizer current = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer = current;
        current.setRecognitionListener(new RecognitionListener() {
            // Results that arrive after stopping belong to an old session and are ignored.
            private boolean old() { return recognizer != current; }

            @Override public void onPartialResults(Bundle results) {
                String text = firstResult(results);
                InputConnection ic = getCurrentInputConnection();
                if (!old() && ic != null && text.length() > 0) ic.setComposingText(text, 1);
            }

            @Override public void onResults(Bundle results) {
                if (old()) return;
                String text = firstResult(results);
                InputConnection ic = getCurrentInputConnection();
                if (ic != null && text.length() > 0) ic.commitText(text + " ", 1);
                // Keep listening until the person taps stop or stays silent.
                if (text.length() > 0) startVoice();
                else endWith("আবার বলতে চাপুন");
            }

            @Override public void onError(int error) {
                if (!old()) endWith(errorText(error));
            }

            private void endWith(String message) {
                stopVoice();
                voiceStatus = message;
                render();
            }

            @Override public void onReadyForSpeech(Bundle params) { }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float rms) { }
            @Override public void onBufferReceived(byte[] buffer) { }
            @Override public void onEndOfSpeech() { }
            @Override public void onEvent(int type, Bundle params) { }
        });
        String language = voiceBangla ? "bn-BD" : "en-US";
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        listening = true;
        voiceStatus = "শুনছি… বলুন";
        current.startListening(intent);
        render();
    }

    private void stopVoice() {
        listening = false;
        if (recognizer == null) return;
        SpeechRecognizer r = recognizer;
        recognizer = null;
        r.destroy();
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.finishComposingText();
    }

    private static String firstResult(Bundle results) {
        java.util.ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return list == null || list.isEmpty() ? "" : list.get(0);
    }

    private static String errorText(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "ইন্টারনেট চালু করে আবার চাপুন";
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "শুনতে পাইনি, আবার চাপুন";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "মাইক পারমিশন নেই (Google app এও মাইক অন করুন)";
            case 12:
            case 13:
                return "এই ভাষার ভয়েস ফোনে নেই";
            default:
                return "সমস্যা হয়েছে (" + error + "), আবার চাপুন";
        }
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
