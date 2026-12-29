package com.ticketbooking.event;

import java.util.regex.Pattern;

/** Every venue uses the same 140-seat plan: rows A to K without I, 14 seats in each. */
public final class SeatLayout {
    public enum Tier { PREMIUM, GOLD, SILVER }

    public static final String ROWS = "ABCDEFGHJK";
    public static final int SEATS_PER_ROW = 14;
    public static final int CAPACITY = ROWS.length() * SEATS_PER_ROW;
    private static final Pattern CODE = Pattern.compile("[A-HJK]([1-9]|1[0-4])");

    private SeatLayout() {}

    public static boolean valid(String code) {
        return code != null && CODE.matcher(code).matches();
    }

    public static Tier tier(char row) {
        int i = ROWS.indexOf(row);
        return i < 2 ? Tier.PREMIUM : i < 6 ? Tier.GOLD : Tier.SILVER;
    }
}
