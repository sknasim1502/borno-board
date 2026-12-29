package com.sknasim.bornoboard;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** Clipboard history: unpinned items are removed after 2 hours, pinned ones stay. */
final class ClipStore {
    static final long LIFETIME_MS = 2L * 60 * 60 * 1000;
    long lifetime = LIFETIME_MS;
    static final int MAX_UNPINNED = 50;
    static final int MAX_LENGTH = 20000;

    static final class Item {
        final String text;
        long time;
        boolean pinned;
        Item(String text, long time, boolean pinned) { this.text = text; this.time = time; this.pinned = pinned; }
    }

    private final List<Item> items = new ArrayList<>();

    void add(String text, long now) {
        if (text == null || text.trim().isEmpty() || text.length() > MAX_LENGTH) return;
        Item old = find(text);
        boolean pinned = old != null && old.pinned;
        if (old != null) items.remove(old);
        items.add(0, new Item(text, now, pinned));
        int unpinned = 0;
        for (Iterator<Item> it = items.iterator(); it.hasNext(); ) {
            if (!it.next().pinned && ++unpinned > MAX_UNPINNED) it.remove();
        }
    }

    boolean purge(long now) { return items.removeIf(i -> !i.pinned && now - i.time >= lifetime); }

    /** Pinned first, then newest first. */
    List<Item> list(long now) {
        purge(now);
        List<Item> out = new ArrayList<>(items);
        out.sort((a, b) -> Boolean.compare(b.pinned, a.pinned));
        return out;
    }

    /** Unpinning starts a fresh 2 hour timer. */
    void togglePin(Item i, long now) {
        i.pinned = !i.pinned;
        if (!i.pinned) i.time = now;
    }

    void delete(Item i) { items.remove(i); }

    void clearUnpinned() { items.removeIf(i -> !i.pinned); }

    private Item find(String text) {
        for (Item i : items) if (i.text.equals(text)) return i;
        return null;
    }

    String save() {
        StringBuilder b = new StringBuilder();
        for (Item i : items) {
            b.append(i.time).append(' ').append(i.pinned ? 1 : 0).append(' ')
             .append(Base64.getEncoder().encodeToString(i.text.getBytes(StandardCharsets.UTF_8))).append('\n');
        }
        return b.toString();
    }

    void load(String data) {
        items.clear();
        for (String line : data.split("\n")) {
            String[] f = line.split(" ");
            if (f.length != 3) continue;
            try {
                items.add(new Item(new String(Base64.getDecoder().decode(f[2]), StandardCharsets.UTF_8),
                        Long.parseLong(f[0]), f[1].equals("1")));
            } catch (IllegalArgumentException ignored) { }
        }
    }
}
