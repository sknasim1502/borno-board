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
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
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

    private static final int KEYS = 0, CLIPS = 1, VOICE = 2, EMOJI = 3, EDIT = 4;
    private static final String[][] HINTS = {
            {"৳", "%", "_", ";", "<", ">", "+", "=", "[", "]"},
            {"@", "#", "&", "*", "-", "!", "?", "(", ")"},
            {"\"", null, null, null, "'", ":", "/"},
    };
    private static final String EMOJIS = "😀 😃 😄 😁 😆 😅 😂 🤣 😊 😇 🙂 😉 😍 🥰 😘 😋 😜 🤪 🤗 🤔 🤫 😐 😏 😒 🙄 😬 😌 😔 😪 😴 😷 🤒 "
            + "🥵 🥶 😵 🤯 🥳 😎 🤓 😕 😟 😮 😲 🥺 😢 😭 😱 😓 😤 😡 🤬 💀 👍 👎 👌 🤞 👏 🙌 🤲 🙏 💪 👋 🤝 ❤️ "
            + "🧡 💛 💚 💙 💜 🖤 💔 💕 💯 🔥 ✨ 🎉 🎂 🎁 🌹 🌸 ⭐ 🌙 ☀️ 🌧️ ☕ 🍚 🍛 🍗 🍰 🍎 ⚽ 🏏 🚗 🏠 📱 ✅";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final StringBuilder buffer = new StringBuilder();
    private final ClipStore clips = new ClipStore();
    private Avro avro;
    private SharedPreferences prefs;
    private ClipboardManager clipboard;
    private LinearLayout root;

    private boolean bangla, symbols, shift, capsLock, plainField, passwordField;
    private int panel = KEYS;
    private long lastShiftTap;
    private Settings settings;

    private SpeechRecognizer recognizer;
    private boolean listening, voiceBangla;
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
        stopVoice();
        panel = KEYS;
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
        if (panel == CLIPS) render();
    }

    private void saveClips() { prefs.edit().putString("clips", clips.save()).apply(); }

    // ---- views ----

    private void render() {
        if (root == null) return;
        root.removeAllViews();
        settings = new Settings(prefs);
        clips.lifetime = settings.clipHours * 60L * 60 * 1000;
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{settings.background(), settings.backgroundBottom()}));

        LinearLayout top = row(44);
        top.addView(tool(R.drawable.ic_swap, "ভাষা বদলান", v -> switchLanguage()));
        top.addView(tool(R.drawable.ic_emoji, "ইমোজি", v -> show(EMOJI)));
        top.addView(tool(R.drawable.ic_clipboard, "ক্লিপবোর্ড", v -> show(CLIPS)));
        top.addView(tool(R.drawable.ic_cursor, "লেখা এডিট", v -> show(EDIT)));
        KeyView numbers = tool(0, "সংখ্যা", v -> {
            symbols = !symbols;
            panel = KEYS;
            stopVoice();
            render();
        });
        numbers.setText("123");
        numbers.setTextSize(15);
        top.addView(numbers);
        top.addView(tool(R.drawable.ic_settings, "সেটিংস", v -> open(SetupActivity.class)));
        top.addView(tool(R.drawable.ic_mic, "ভয়েস টাইপিং", v -> toggleVoice()));
        root.addView(top);

        if (panel == VOICE) renderVoice();
        else if (panel == CLIPS) renderClips();
        else if (panel == EMOJI) renderEmoji();
        else if (panel == EDIT) renderEdit();
        else renderKeys();
    }

    /** Opens a panel, or goes back to the keys if it is already open. */
    private void show(int wanted) {
        stopVoice();
        finishWord();
        panel = panel == wanted ? KEYS : wanted;
        render();
    }

    private void switchLanguage() {
        stopVoice();
        finishWord();
        panel = KEYS;
        bangla = !bangla;
        prefs.edit().putBoolean("bangla", bangla).apply();
        render();
    }

    private void renderKeys() {
        String[] rows = symbols ? SYMBOLS : LETTERS;
        if (settings.numberRow && !symbols) {
            LinearLayout line = row(Math.round(settings.keyHeight * 0.75f));
            for (char c : "1234567890".toCharArray()) {
                String latin = String.valueOf(c);
                String bn = String.valueOf((char) ('\u09E6' + c - '0'));
                String main = composingBangla() ? bn : latin;
                String other = composingBangla() ? latin : bn;
                KeyView k = key(main, 1, v -> type(latin));
                hint(k, other);
                line.addView(k);
            }
            root.addView(line);
        }
        for (int r = 0; r < rows.length; r++) {
            LinearLayout line = row(settings.keyHeight);
            if (r == 1 && !symbols) line.addView(gap(0.5f));
            if (r == 2 && !symbols) {
                int arrow = capsLock ? R.drawable.ic_caps : shift ? R.drawable.ic_shift_on : R.drawable.ic_shift;
                line.addView(functionKey(arrow, "shift", 1.5f, v -> tapShift()));
            }
            for (int i = 0; i < rows[r].length(); i++) {
                char c = rows[r].charAt(i);
                // Capitals are only printed on the keys; what is typed follows shift.
                String typed = String.valueOf(shift && !symbols ? Character.toUpperCase(c) : c);
                String label = symbols ? typed : String.valueOf(Character.toUpperCase(c));
                if (!symbols && composingBangla() && !shift) label = typed;
                KeyView k = key(label, 1, v -> type(typed));
                if (!symbols && HINTS[r][i] != null) hint(k, HINTS[r][i]);
                line.addView(k);
            }
            if (r == 1 && !symbols) line.addView(gap(0.5f));
            if (r == 2) line.addView(deleteKey(1.5f));
            root.addView(line);
        }
        LinearLayout bottom = row(settings.keyHeight);
        KeyView page = key(symbols ? "ABC" : "?123", 1.6f, v -> { symbols = !symbols; render(); });
        paint(page, settings.functionColor());
        bottom.addView(page);
        KeyView emoji = functionKey(R.drawable.ic_emoji, "ইমোজি", 1, v -> show(EMOJI));
        emoji.setOnLongClickListener(v -> {
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker();
            return true;
        });
        bottom.addView(emoji);
        KeyView comma = key(",", 1, v -> type(","));
        paint(comma, settings.functionColor());
        bottom.addView(comma);
        bottom.addView(spaceKey(4.6f));
        KeyView dot = key(".", 1, v -> type("."));
        paint(dot, settings.functionColor());
        bottom.addView(dot);
        bottom.addView(functionKey(R.drawable.ic_enter, "enter", 1.6f, v -> enter()));
        root.addView(bottom);
    }

    /** Holding a key types the small symbol in its corner, exactly as shown. */
    private void hint(KeyView k, String symbol) {
        k.hint = symbol;
        k.setOnLongClickListener(v -> {
            feedback();
            insert(symbol);
            return true;
        });
    }

    private void insert(String text) {
        finishWord();
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(text, 1);
    }

    /** Tap for a space, slide left or right to change the language. */
    private KeyView spaceKey(float weight) {
        KeyView k = key("◀    " + (composingBangla() ? "বাংলা" : "English") + "    ▶", weight, null);
        k.setTextSize(16);
        float[] downX = new float[1];
        k.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX[0] = e.getX();
                    v.setPressed(true);
                    feedback();
                    break;
                case MotionEvent.ACTION_UP:
                    v.setPressed(false);
                    if (Math.abs(e.getX() - downX[0]) > dp(40)) switchLanguage();
                    else space();
                    break;
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    break;
                default:
                    break;
            }
            return true;
        });
        return k;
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

    private void renderEmoji() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        String[] all = EMOJIS.split(" ");
        LinearLayout line = null;
        for (int i = 0; i < all.length; i++) {
            if (i % 8 == 0) {
                line = row(48);
                list.addView(line);
            }
            String e = all[i];
            KeyView k = key(e, 1, v -> insert(e));
            k.setBackground(null);
            k.setTextSize(24);
            line.addView(k);
        }
        for (int i = all.length % 8; i != 0 && i < 8; i++) line.addView(gap(1));
        addScrolling(list);
        LinearLayout bottom = row(settings.keyHeight);
        bottom.addView(key("ABC", 1.5f, v -> show(EMOJI)));
        bottom.addView(spaceKey(4));
        bottom.addView(deleteKey(1.5f));
        root.addView(bottom);
    }

    private void renderEdit() {
        LinearLayout actions = row(settings.keyHeight);
        actions.addView(key("সব সিলেক্ট", 1, v -> menu(android.R.id.selectAll)));
        actions.addView(key("কপি", 1, v -> menu(android.R.id.copy)));
        actions.addView(key("কাট", 1, v -> menu(android.R.id.cut)));
        actions.addView(key("পেস্ট", 1, v -> menu(android.R.id.paste)));
        root.addView(actions);
        LinearLayout up = row(settings.keyHeight);
        up.addView(gap(1));
        up.addView(key("▲", 1, v -> move(KeyEvent.KEYCODE_DPAD_UP)));
        up.addView(gap(1));
        root.addView(up);
        LinearLayout sides = row(settings.keyHeight);
        sides.addView(key("◀", 1, v -> move(KeyEvent.KEYCODE_DPAD_LEFT)));
        sides.addView(key("▼", 1, v -> move(KeyEvent.KEYCODE_DPAD_DOWN)));
        sides.addView(key("▶", 1, v -> move(KeyEvent.KEYCODE_DPAD_RIGHT)));
        root.addView(sides);
        LinearLayout bottom = row(settings.keyHeight);
        bottom.addView(key("ABC", 2, v -> show(EDIT)));
        bottom.addView(deleteKey(1));
        root.addView(bottom);
    }

    private void menu(int action) {
        finishWord();
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.performContextMenuAction(action);
    }

    private void move(int keyCode) {
        finishWord();
        sendDownUpKeyEvents(keyCode);
    }

    private void addScrolling(LinearLayout list) {
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, dp(settings.keyHeight * 3)));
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
        addScrolling(list);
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

    private KeyView key(String label, float weight, View.OnClickListener click) {
        KeyView t = new KeyView(this);
        t.setText(label);
        t.setTextColor(settings.text());
        t.setTextSize(label.length() > 1 ? 16 : 23);
        if (settings.roundFont) t.setTypeface(Typeface.create("casual", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(2), 0, dp(2), 0);
        paint(t, settings.keyColor());
        if (click != null) {
            t.setOnClickListener(v -> {
                feedback();
                click.onClick(v);
            });
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, weight);
        p.setMargins(dp(3), dp(3), dp(3), dp(2));
        t.setLayoutParams(p);
        return t;
    }

    /** Rounded key with a thin shadow along its lower edge. */
    private void paint(View key, int color) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, shape(settings.pressedColor()));
        states.addState(new int[]{}, shape(color));
        key.setBackground(states);
    }

    private LayerDrawable shape(int color) {
        GradientDrawable shadow = new GradientDrawable();
        shadow.setColor(0x66000000);
        shadow.setCornerRadius(dp(5));
        GradientDrawable face = new GradientDrawable();
        face.setColor(color);
        face.setCornerRadius(dp(5));
        LayerDrawable layers = new LayerDrawable(new android.graphics.drawable.Drawable[]{shadow, face});
        layers.setLayerInset(1, 0, 0, 0, dp(2));
        return layers;
    }

    private KeyView functionKey(int image, String name, float weight, View.OnClickListener click) {
        KeyView k = key("", weight, click);
        k.icon = getDrawable(image).mutate();
        k.setContentDescription(name);
        paint(k, settings.functionColor());
        return k;
    }

    /** A toolbar button: an icon with no key behind it. */
    private KeyView tool(int image, String name, View.OnClickListener click) {
        KeyView k = key("", 1, click);
        if (image != 0) k.icon = getDrawable(image).mutate();
        k.setContentDescription(name);
        k.setBackground(null);
        return k;
    }

    /** Deletes once on touch, then repeats while held. */
    private KeyView deleteKey(float weight) {
        KeyView t = functionKey(R.drawable.ic_delete, "delete", weight, null);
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
        if (panel == VOICE) {
            stopVoice();
            panel = KEYS;
            render();
            return;
        }
        if (passwordField) return;
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            open(PermissionActivity.class);
            return;
        }
        finishWord();
        panel = VOICE;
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
