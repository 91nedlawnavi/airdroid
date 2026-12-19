package dev.airdroid.probe;

import java.net.InetAddress;
import java.util.HexFormat;
import java.util.List;

public final class ServiceAnswersFixture {
    // Standalone, uncompressed mDNS records for the synthetic receiver.
    private static final String TYPE = "085f61697264726f70045f746370056c6f63616c00";
    private static final String INSTANCE = "0c616263646566313233343536" + TYPE;
    private static final String HOST = "086164616263646566056c6f63616c00";
    private static final String PTR = TYPE + "000c00010000000a0022" + INSTANCE;
    private static final String SRV = INSTANCE + "002180010000000a0016000000002242" + HOST;
    private static final String TXT = INSTANCE + "001080010000000a000a09666c6167733d313337";
    private static final String A = HOST + "000180010000000a0004c0a80101";
    private static final String AAAA = HOST + "001c80010000000a0010fe800000000000000000000000000001";

    private static void check(byte[] packet, String expected) {
        if (MdnsQuestions.classify(packet, packet.length) != 0) {
            throw new AssertionError("Self-response counted as question");
        }
        String encoded = HexFormat.of().formatHex(packet);
        if (!encoded.equals(expected)) throw new AssertionError("Unexpected mDNS reply " + encoded);
        System.out.println(encoded);
    }

    public static void main(String[] args) throws Exception {
        ServiceAnswers test = new ServiceAnswers("abcdef123456", "adabcdef", 8770);
        List<InetAddress> addresses = List.of(InetAddress.getByName("192.168.1.1"),
                InetAddress.getByName("fe80::1"));
        check(test.packet(MdnsQuestions.BROWSE, addresses, false),
                "000084000000000100000000" + PTR);
        check(test.packet(MdnsQuestions.RESOLVE, addresses, false),
                "000084000000000200000000" + SRV + TXT);
        check(test.packet(MdnsQuestions.CONTROL, addresses, false),
                "000084000000000200000000" + A + AAAA);
        check(test.packet(MdnsQuestions.RESOLVE, addresses, true),
                "000084000000000200000002" + SRV + TXT + A + AAAA);
        int txtOnly = StagedReceiver.answerMask(MdnsQuestions.RESOLVE | MdnsQuestions.ASKED_TXT, true);
        check(test.packet(txtOnly, addresses, false), "000084000000000100000000" + TXT);
        int srvOnly = StagedReceiver.answerMask(MdnsQuestions.RESOLVE | MdnsQuestions.ASKED_SRV, true);
        check(test.packet(srvOnly, addresses, false), "000084000000000100000000" + SRV);
        int any = StagedReceiver.answerMask(MdnsQuestions.RESOLVE | MdnsQuestions.ASKED_ANY, true);
        check(test.packet(any, addresses, false), "000084000000000200000000" + SRV + TXT);
    }
}
