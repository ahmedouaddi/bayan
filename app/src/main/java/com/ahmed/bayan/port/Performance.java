package com.ahmed.bayan.port;

/**
 * Adapter for the one type the ported gesture classes take from SandFly's Performance:
 * EventId. SandFly: Copyright the SandFly authors, Apache License 2.0. Bayan has no
 * performance tracing, so an EventId here is only a label.
 */
public final class Performance {

    private Performance() {}

    public static final EventId EVENT_ID_UNTRACKED = new EventId(0);

    private static final Performance INSTANCE = new Performance();

    /** SandFly's callers ask for the instance; there is only one. */
    public static Performance getInstance() {
        return INSTANCE;
    }

    /** SandFly records motion event timing here; Bayan does not trace, so this does nothing. */
    public void onGestureLastMotionEventTime(EventId eventId, long timeMs) {}

    /** A label for one handled event. */
    public static final class EventId {
        public final long id;

        public EventId(long id) {
            this.id = id;
        }

        @Override public String toString() {
            return "EventId(" + id + ")";
        }
    }
}
