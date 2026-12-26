package com.conasg.modernwarfare.core.vehicle;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Decides which tips somebody still needs. Each is shown for a while when it is of use, and never again once they have used
 * its key a few times, or have left it alone so often that they plainly do not care.
 */
public final class Coach {

    /** Using something this often is knowing it. */
    public static final int KNOWS = 3;
    /** Shown this often in vain, it gives up. */
    public static final int PATIENCE = 6;
    public static final int AT_ONCE = 3;
    /** All in ticks: how long a tip stays, how long after its key was pressed, and how soon pressing it again counts. */
    public static final int STAYS = 240;
    public static final int NODS = 14;
    private static final int COUNTS_AGAIN = 40;
    /** A tip that was of no use for so long may come back. */
    private static final int RESTS = 200;

    /**
     * One tip on the screen.
     *
     * @param shown ticks it has been there
     * @param done  whether they have just done it
     */
    public record Line(SeatTip tip, int shown, boolean done) {
    }

    private static final class Lesson {
        private int uses;
        private int showings;
        private int shown;
        private int nod;
        private int idle = RESTS;
        private int sinceUse = COUNTS_AGAIN;
        private boolean over;
    }

    private final Map<SeatTip, Lesson> lessons = new EnumMap<>(SeatTip.class);
    private boolean learnt;

    public Coach() {
        forget();
    }

    /** Starts from the beginning. */
    public void forget() {
        for (SeatTip tip : SeatTip.values()) {
            lessons.put(tip, new Lesson());
        }
        learnt = true;
    }

    private Lesson of(SeatTip tip) {
        return lessons.get(tip);
    }

    public boolean isKnown(SeatTip tip) {
        return of(tip).uses >= KNOWS || (of(tip).showings >= PATIENCE && of(tip).shown == 0);
    }

    /** They have used the key, whether told to or not. */
    public void used(SeatTip tip) {
        Lesson lesson = of(tip);
        if (lesson.shown > 0 && !lesson.over) {
            lesson.nod = NODS;
        }
        lesson.over = true;
        lesson.idle = 0;
        if (lesson.sinceUse >= COUNTS_AGAIN && lesson.uses < KNOWS) {
            lesson.uses++;
            learnt = true;
        }
        lesson.sinceUse = 0;
    }

    /**
     * One tick later.
     *
     * @param useful what would be of use now, the most pressing first
     * @param quiet  something else needs their eyes, so say nothing
     */
    public List<Line> tick(List<SeatTip> useful, boolean quiet) {
        List<Line> lines = new ArrayList<>();
        for (SeatTip tip : SeatTip.values()) {
            Lesson lesson = of(tip);
            lesson.sinceUse = Math.min(COUNTS_AGAIN, lesson.sinceUse + 1);
            boolean wanted = useful.contains(tip);
            lesson.idle = wanted ? 0 : Math.min(RESTS, lesson.idle + 1);
            if (lesson.idle >= RESTS) {
                lesson.over = false;
                lesson.shown = 0;
            }
            boolean nods = lesson.nod > 0;
            lesson.nod = Math.max(0, lesson.nod - 1);
            if (quiet || lines.size() >= AT_ONCE) {
                continue;
            }
            if (nods) {
                lines.add(new Line(tip, ++lesson.shown, true));
            } else if (wanted && !lesson.over && !isKnown(tip)) {
                if (lesson.shown == 0) {
                    lesson.showings++;
                    learnt = true;
                }
                lines.add(new Line(tip, ++lesson.shown, false));
                lesson.over = lesson.shown >= STAYS;
            }
        }
        return lines;
    }

    /** Whether there is something new to keep since the last time somebody asked. */
    public boolean hasLearnt() {
        boolean was = learnt;
        learnt = false;
        return was;
    }

    /** How often each was used and shown, for {@link #recall}. */
    public String remember(SeatTip tip) {
        return of(tip).uses + "," + of(tip).showings;
    }

    public void recall(SeatTip tip, String kept) {
        String[] parts = kept.split(",", -1);
        try {
            Lesson lesson = of(tip);
            lesson.uses = Math.max(0, Integer.parseInt(parts[0].trim()));
            lesson.showings = parts.length < 2 ? 0 : Math.max(0, Integer.parseInt(parts[1].trim()));
        } catch (NumberFormatException _) {
            // Somebody has been at the file. Then this one is taught again
        }
    }
}
