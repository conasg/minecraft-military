package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.comms.RadioMessagePayload;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Client-side inbox of recent sent/received digital VHF radio SMS messages. */
public final class ClientRadioInbox {

    private static final int MAX_MESSAGES = 24;
    private static final Deque<Entry> MESSAGES = new ArrayDeque<>();

    public record Entry(
            int channel,
            String sender,
            String text,
            int signalPercent,
            boolean jammed,
            boolean outgoing,
            long receivedAtMs
    ) {
    }

    private ClientRadioInbox() {
    }

    public static void add(RadioMessagePayload payload) {
        MESSAGES.addLast(new Entry(
                payload.channel(),
                payload.senderName(),
                payload.text(),
                payload.signalPercent(),
                payload.jammed(),
                payload.outgoing(),
                System.currentTimeMillis()));
        while (MESSAGES.size() > MAX_MESSAGES) {
            MESSAGES.removeFirst();
        }
    }

    public static List<Entry> recent(int max) {
        List<Entry> all = new ArrayList<>(MESSAGES);
        if (all.size() <= max) {
            return all;
        }
        return all.subList(all.size() - max, all.size());
    }

    public static Entry latest() {
        return MESSAGES.peekLast();
    }

    public static void clear() {
        MESSAGES.clear();
    }
}
