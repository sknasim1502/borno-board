package com.sknasim.bornoboard;

import android.content.SharedPreferences;
import android.graphics.Color;

/** The choices made on the settings screen. */
final class Settings {
    static final String[] THEMES = {"কালো", "সাদা", "সবুজ", "নীল"};
    static final int[] HEIGHTS = {44, 50, 58};
    static final String[] HEIGHT_NAMES = {"ছোট", "মাঝারি", "বড়"};
    static final int[] CLIP_HOURS = {1, 2, 6, 24};
    static final String[] CLIP_NAMES = {"১ ঘন্টা", "২ ঘন্টা", "৬ ঘন্টা", "২৪ ঘন্টা"};

    // background, key, pressed key, text, function key, bottom of background
    private static final String[][] COLORS = {
            {"#262626", "#585858", "#8A8A8A", "#FFFFFF", "#222222", "#000000"},
            {"#D9DDE3", "#FFFFFF", "#B8C0CC", "#111111", "#BCC3CD", "#D9DDE3"},
            {"#063B36", "#0F766E", "#14B8A6", "#FFFFFF", "#0A4F49", "#042A26"},
            {"#0B1F3A", "#1D4E89", "#3B82C4", "#FFFFFF", "#14365F", "#06101F"},
    };

    final int theme, keyHeight, clipHours;
    final boolean vibrate, sound, numberRow, roundFont;

    Settings(SharedPreferences p) {
        theme = Math.max(0, Math.min(p.getInt("theme", 0), COLORS.length - 1));
        keyHeight = p.getInt("height", 50);
        clipHours = p.getInt("clipHours", 2);
        vibrate = p.getBoolean("vibrate", true);
        sound = p.getBoolean("sound", false);
        numberRow = p.getBoolean("numberRow", true);
        roundFont = p.getBoolean("roundFont", true);
    }

    int background() { return Color.parseColor(COLORS[theme][0]); }
    int keyColor() { return Color.parseColor(COLORS[theme][1]); }
    int pressedColor() { return Color.parseColor(COLORS[theme][2]); }
    int text() { return Color.parseColor(COLORS[theme][3]); }
    int functionColor() { return Color.parseColor(COLORS[theme][4]); }
    int backgroundBottom() { return Color.parseColor(COLORS[theme][5]); }
}
