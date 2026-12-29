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

    // background, key, pressed key, text
    private static final String[][] COLORS = {
            {"#1F2329", "#353B45", "#5B6575", "#FFFFFF"},
            {"#D9DDE3", "#FFFFFF", "#B8C0CC", "#111111"},
            {"#063B36", "#0F766E", "#14B8A6", "#FFFFFF"},
            {"#0B1F3A", "#1D4E89", "#3B82C4", "#FFFFFF"},
    };

    final int theme, keyHeight, clipHours;
    final boolean vibrate, sound, numberRow;

    Settings(SharedPreferences p) {
        theme = Math.max(0, Math.min(p.getInt("theme", 0), COLORS.length - 1));
        keyHeight = p.getInt("height", 50);
        clipHours = p.getInt("clipHours", 2);
        vibrate = p.getBoolean("vibrate", true);
        sound = p.getBoolean("sound", false);
        numberRow = p.getBoolean("numberRow", false);
    }

    int background() { return Color.parseColor(COLORS[theme][0]); }
    int keyColor() { return Color.parseColor(COLORS[theme][1]); }
    int pressedColor() { return Color.parseColor(COLORS[theme][2]); }
    int text() { return Color.parseColor(COLORS[theme][3]); }
}
