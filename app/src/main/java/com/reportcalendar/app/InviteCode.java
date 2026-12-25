package com.reportcalendar.app;

import java.security.SecureRandom;
import java.util.Locale;

final class InviteCode {
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    static String generate() {
        StringBuilder code = new StringBuilder(5);
        for (int i = 0; i < 5; i++) code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return code.toString();
    }

    static String parse(String text) {
        String raw = text.replaceAll("[\\s-]", "");
        if (raw.matches("(?i)[a-hj-np-z2-9]{5}")) return raw.toUpperCase(Locale.ROOT);
        return "";
    }
}
