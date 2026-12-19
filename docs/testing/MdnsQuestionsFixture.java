package dev.airdroid.probe;

import java.util.Arrays;
import java.util.HexFormat;
import java.util.Random;

public final class MdnsQuestionsFixture {
    private static final String BROWSE = "085f41697244726f70 045f746370 056c6f63616c 00 000c 8001";
    private static final String CONTROL = "076164636865636b 056c6f63616c 00 001c 0001";

    private static byte[] query(int count, String questions) {
        return HexFormat.of().parseHex("0000000000" + "%02x".formatted(count) + "000000000000"
                + questions.replace(" ", ""));
    }

    private static void check(byte[] packet, int expected) {
        int actual = MdnsQuestions.classify(packet, packet.length);
        if (actual != expected) throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) {
        if (args.length == 2) {
            check(HexFormat.of().parseHex(args[0]),
                    MdnsQuestions.BROWSE | MdnsQuestions.RESOLVE | MdnsQuestions.ASKED_SRV
                            | MdnsQuestions.CONTROL);
            check(HexFormat.of().parseHex(args[1]), 0);
        }
        byte[] browse = query(1, BROWSE);
        check(browse, MdnsQuestions.BROWSE);
        check(query(1, CONTROL), MdnsQuestions.CONTROL);
        check(query(1, CONTROL.replace("001c", "0001")), MdnsQuestions.CONTROL);
        check(query(1, BROWSE.replace("000c", "00ff")), MdnsQuestions.BROWSE);
        check(query(1, BROWSE.replace("8001", "0003")), 0);
        check(query(1, BROWSE.replace("000c", "0001")), 0);
        check(query(1, BROWSE.replace("726f70", "726f71")), 0);
        check(query(1, "0178" + BROWSE), 0);
        byte[] combined = query(4, BROWSE + " 0178 c00c 0021 0001 0179 c00c 0010 0001 " + CONTROL);
        check(combined, MdnsQuestions.BROWSE | MdnsQuestions.RESOLVE | MdnsQuestions.ASKED_SRV
                | MdnsQuestions.ASKED_TXT | MdnsQuestions.CONTROL);
        MdnsQuestions exact = new MdnsQuestions("x", "test");
        byte[] named = query(1, "0158" + BROWSE.replace("000c", "00ff"));
        if (exact.match(named, named.length) != (MdnsQuestions.RESOLVE | MdnsQuestions.ASKED_ANY)
                || exact.match(combined, combined.length)
                != (MdnsQuestions.RESOLVE | MdnsQuestions.ASKED_SRV | MdnsQuestions.BROWSE)) {
            throw new AssertionError("Receiver-specific questions mismatched");
        }
        for (int n = 0; n < combined.length; n++) {
            // The receive buffer can contain stale bytes beyond the datagram length.
            if (MdnsQuestions.classify(combined, n) != 0) throw new AssertionError("Truncated at " + n);
        }
        byte[] response = Arrays.copyOf(browse, browse.length);
        response[2] = (byte) 0x84;
        check(response, 0);
        check(query(1, "c00c 000c 0001"), 0);
        check(query(2, BROWSE + "c025 000c 0001"), 0);
        check(query(2, BROWSE + "ffff 000c 0001"), 0);
        check(query(2, BROWSE + "40 000c 0001"), 0);
        Random random = new Random(6);
        for (int test = 0; test < 10_000; test++) {
            byte[] buffer = new byte[12 + random.nextInt(500)];
            random.nextBytes(buffer);
            buffer[2] = 0;
            buffer[4] = 0;
            buffer[5] = 1;
            MdnsQuestions.classify(buffer, buffer.length);
        }
        System.out.println("mDNS question checks passed.");
    }
}
