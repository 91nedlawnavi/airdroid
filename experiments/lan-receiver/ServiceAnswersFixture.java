package dev.airdroid.probe;

import java.io.IOException;
import java.net.InetAddress;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;

import dev.airdroid.probe.StagedReceiver.Mode;

import static dev.airdroid.probe.MdnsQuestions.*;

public final class ServiceAnswersFixture {
    // Standalone, uncompressed mDNS records for the synthetic receiver.
    private static final String TYPE = "085f61697264726f70045f746370056c6f63616c00";
    private static final String INSTANCE = "0c616263646566313233343536" + TYPE;
    private static final String HOST = "086164616263646566056c6f63616c00";
    private static final String PTR = TYPE + "000c00010000000a0022" + INSTANCE;
    private static final String SRV = INSTANCE + "002180010000000a0016000000002242" + HOST;
    private static final String TXT = INSTANCE + "001080010000000a000a09666c6167733d313337";
    private static final String TXT_30S = INSTANCE + "001080010000001e000a09666c6167733d313337";
    private static final String TXT_1019 = INSTANCE + "001080010000000a000b0a666c6167733d31303139";
    private static final String A = HOST + "000180010000000a0004c0a80101";
    private static final String AAAA = HOST + "001c80010000000a0010fe800000000000000000000000000001";

    private static void check(ServiceAnswers service, Mode mode, int matches, String expected)
            throws IOException {
        int answers = StagedReceiver.answerMask(matches, mode);
        int additional = StagedReceiver.additionalMask(answers, mode);
        byte[] packet = service.packet(answers, additional, List.of(
                InetAddress.getByName("192.168.1.1"), InetAddress.getByName("fe80::1")));
        if (MdnsQuestions.classify(packet, packet.length) != 0) {
            throw new AssertionError("Self-response counted as question");
        }
        String encoded = HexFormat.of().formatHex(packet);
        if (!encoded.equals(expected)) throw new AssertionError("Unexpected mDNS reply " + encoded);
        System.out.println(encoded);
    }

    private static void checkRateLimit() {
        StagedReceiver.Family family = new StagedReceiver.Family();
        long second = TimeUnit.SECONDS.toNanos(1);
        int txt = RESOLVE | ASKED_TXT;
        int srv = RESOLVE | ASKED_SRV;
        // A failed send does not consume the slot. A successful TXT send leaves SRV available.
        family.due(txt, 0);
        if ((family.due(txt, 0) & ASKED_TXT) == 0) throw new AssertionError("Retry suppressed");
        family.sent(ASKED_TXT, 0);
        int due = family.due(srv, second / 2);
        if ((due & (ASKED_TXT | ASKED_SRV)) != ASKED_SRV) throw new AssertionError("SRV blocked");
        family.sent(ASKED_SRV, second / 2);
        if ((family.due(txt, second - 1) & ASKED_TXT) != 0
                || (family.due(txt, second) & (ASKED_TXT | ASKED_SRV)) != ASKED_TXT) {
            throw new AssertionError("Independent one-second limits failed");
        }
        int full = BROWSE | StagedReceiver.additionalMask(BROWSE, Mode.COMPLETE);
        family.sent(full, second * 2);
        if ((family.due(RESOLVE | ASKED_ANY, second * 2) & full) != 0
                || family.sent != 3 || family.txt != 4 || family.srv != 1 || family.any != 1) {
            throw new AssertionError("Additional records or suppressed queries miscounted");
        }
    }

    private static void checkTiming() {
        StagedReceiver.TxtTiming timing = new StagedReceiver.TxtTiming();
        long second = TimeUnit.SECONDS.toNanos(1);
        timing.question(second); // No earlier answer.
        timing.sent(second);
        timing.question(second + second / 2 - 1); // Same burst.
        timing.sent(second * 2); // The other family sent the same answer later.
        timing.question(second * 10);
        timing.sent(second * 10);
        timing.question(second * 34);
        timing.question(second * 34 + 1); // No intervening send, same sample.
        if (timing.sends != 3 || !" 8.0 24.0".equals(timing.gaps)) {
            throw new AssertionError("Unexpected TXT intervals" + timing.gaps);
        }
    }

    public static void main(String[] args) throws Exception {
        ServiceAnswers test = new ServiceAnswers("abcdef123456", "adabcdef", 8770, 10, 137);
        int txt = RESOLVE | ASKED_TXT;
        int srv = RESOLVE | ASKED_SRV;
        check(test, Mode.SEPARATE, BROWSE, "000084000000000100000000" + PTR);
        check(test, Mode.TOGETHER, txt, "000084000000000200000000" + SRV + TXT);
        check(test, Mode.SEPARATE, CONTROL, "000084000000000200000000" + A + AAAA);
        check(test, Mode.BUNDLE, txt,
                "000084000000000200000002" + SRV + TXT + A + AAAA);
        check(test, Mode.SEPARATE, txt, "000084000000000100000000" + TXT);
        check(test, Mode.SEPARATE, srv, "000084000000000100000000" + SRV);
        check(test, Mode.SEPARATE, RESOLVE | ASKED_ANY, "000084000000000200000000" + SRV + TXT);

        check(test, Mode.SEPARATE, BROWSE | txt, "000084000000000200000000" + PTR + TXT);
        check(test, Mode.COMPLETE, BROWSE,
                "000084000000000100000004" + PTR + SRV + TXT + A + AAAA);
        // Explicit answers must precede the additional records and appear only once.
        check(test, Mode.COMPLETE, BROWSE | txt,
                "000084000000000200000003" + PTR + TXT + SRV + A + AAAA);
        check(test, Mode.COMPLETE, srv | CONTROL,
                "000084000000000300000001" + SRV + A + AAAA + TXT);
        check(test, Mode.COMPLETE, BROWSE | srv | txt | CONTROL,
                "000084000000000500000000" + PTR + SRV + TXT + A + AAAA);

        check(new ServiceAnswers("abcdef123456", "adabcdef", 8770, 30, 137), Mode.COMPLETE, BROWSE,
                "000084000000000100000004" + PTR + SRV + TXT_30S + A + AAAA);
        check(new ServiceAnswers("abcdef123456", "adabcdef", 8770, 10, 1019), Mode.COMPLETE, BROWSE,
                "000084000000000100000004" + PTR + SRV + TXT_1019 + A + AAAA);
        checkRateLimit();
        checkTiming();
    }
}
