package com.norman.openworldeditor.network.protocol;

/**
 * Client-side mirror of the last {@link SelectionStatePayload} the server sent.
 *
 * <p>The client never computes the selection itself: clicks are just candidates, and this mirror is
 * only written from a packet. Everything that draws the selection reads it from here.
 */
public final class ClientSelectionState {

    private static volatile SelectionStatePayload current = SelectionStatePayload.inactive();

    private ClientSelectionState() {
    }

    public static SelectionStatePayload current() {
        return current;
    }

    public static void apply(SelectionStatePayload payload) {
        current = payload;
    }

    public static void reset() {
        current = SelectionStatePayload.inactive();
    }
}
