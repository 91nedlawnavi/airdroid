package dev.airdroid.probe;

import java.util.Arrays;
import java.util.HexFormat;

public final class AirDropSignalFixture {
    public static void main(String[] args) {
        HexFormat hex = HexFormat.ofDelimiter(" ");
        byte[] baseline = AirDropSignal.baseline();
        byte[] anonymous = AirDropSignal.anonymousV3(hex.parseHex("12 34 56"));

        check(AirDropSignal.APPLE_COMPANY_ID == 0x004c, "Apple company ID");
        check(Arrays.equals(baseline, hex.parseHex(
                "05 12 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00")),
                "v0.4 baseline payload");
        check(Arrays.equals(anonymous, hex.parseHex(
                "05 12 40 12 34 56 00 00 00 00 03 00 00 00 00 00 00 00 00 00")),
                "Owly anonymous v3 reference payload");
        check(AirDropSignal.readVersion(baseline) == 0, "Baseline version byte");
        check(AirDropSignal.readVersion(anonymous) == 3, "Anonymous version byte");
        check(AirDropSignal.readVersion(Arrays.copyOf(anonymous, 19)) == AirDropSignal.VERSION_UNAVAILABLE,
                "Truncated payload has no displayed version");
        anonymous[0] = 0x06;
        check(AirDropSignal.readVersion(anonymous) == AirDropSignal.VERSION_UNAVAILABLE,
                "Non-AirDrop header has no displayed version");
        System.out.println("AirDrop packet fixtures passed.");
    }

    private static void check(boolean condition, String description) {
        if (!condition) {
            throw new AssertionError(description);
        }
    }
}
