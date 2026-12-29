package com.ticketbooking.testing;

/**
 * Switchable defects for testing practice. SPOILER: the names give the answers away.
 * The API and the UI show only the id and the level. Nothing here has any effect unless test mode is on.
 */
public enum Bug {
    FILTER_IGNORES_CITY("BUG-01", Level.EASY),
    PRICE_SORT_REVERSED("BUG-02", Level.EASY),
    FEE_CHARGED_ONCE("BUG-03", Level.EASY),
    SHORT_PASSWORD_ACCEPTED("BUG-04", Level.EASY),
    SEAT_LIMIT_OFF_BY_ONE("BUG-05", Level.MEDIUM),
    EXPIRED_COUPON_ACCEPTED("BUG-06", Level.MEDIUM),
    FULL_REFUND_INSIDE_24H("BUG-07", Level.MEDIUM),
    CANCEL_KEEPS_SEATS("BUG-08", Level.MEDIUM),
    TICKET_REUSE_ALLOWED("BUG-09", Level.MEDIUM),
    NO_ACCOUNT_LOCK("BUG-10", Level.MEDIUM),
    READ_OTHERS_BOOKING("BUG-11", Level.HARD),
    DOUBLE_CHARGE("BUG-12", Level.HARD),
    DOUBLE_BOOKING("BUG-13", Level.HARD),
    SLOW_SEAT_MAP("BUG-14", Level.HARD),
    LATE_PAYMENT_NOT_REFUNDED("BUG-15", Level.HARD);

    public enum Level { EASY, MEDIUM, HARD }

    public final String id;
    public final Level level;

    Bug(String id, Level level) {
        this.id = id;
        this.level = level;
    }
}
