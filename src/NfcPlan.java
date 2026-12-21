package net.stellafield.lumintap;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** Daily local-time intervals, inclusive off time and exclusive on time. */
final class NfcPlan {
    static final int DAY = 1440;

    static final class Window {
        final int off, on;

        Window(int off, int on) {
            if (off < 0 || off >= DAY || on < 0 || on >= DAY || on == off)
                throw new IllegalArgumentException("Invalid NFC window");
            this.off = off;
            this.on = on;
        }
    }

    final List<Window> windows;
    private final BitSet quiet = new BitSet(DAY);

    NfcPlan(List<Window> windows) {
        this.windows = new ArrayList<>(windows);
        for (Window w : windows) {
            if (w.off < w.on) quiet.set(w.off, w.on);
            else {
                quiet.set(w.off, DAY);
                quiet.set(0, w.on);
            }
        }
    }

    boolean usable() {
        return !quiet.isEmpty() && quiet.cardinality() < DAY;
    }

    boolean offAt(ZonedDateTime time) {
        return quiet.get(time.getHour() * 60 + time.getMinute());
    }

    ZonedDateTime next(ZonedDateTime now) {
        if (!usable()) return null;
        boolean off = offAt(now);
        // Walk elapsed minutes so skipped and repeated local times follow the zone.
        ZonedDateTime t = now.withSecond(0).withNano(0);
        for (int i = 0; i < 3 * DAY; i++) {
            t = t.plusMinutes(1);
            if (offAt(t) != off) return t;
        }
        return null;
    }

    String encode() {
        StringBuilder out = new StringBuilder();
        for (Window w : windows) out.append(w.off).append(',').append(w.on).append(';');
        return out.toString();
    }

    static NfcPlan decode(String value, int oldOff, int oldOn) {
        List<Window> windows = new ArrayList<>();
        if (value == null) value = oldOff + "," + oldOn;
        for (String row : value.split(";")) {
            String[] times = row.split(",");
            if (times.length != 2) continue;
            try {
                windows.add(new Window(Integer.parseInt(times[0]), Integer.parseInt(times[1])));
            } catch (IllegalArgumentException ignored) {
                // Skip only the damaged entry.
            }
        }
        return new NfcPlan(windows);
    }
}
