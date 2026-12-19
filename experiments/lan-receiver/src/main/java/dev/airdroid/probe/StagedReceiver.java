package dev.airdroid.probe;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

public final class StagedReceiver implements AutoCloseable, HotspotQuestions.Responder {
    private final String hostname;
    private final int port;
    private final HotspotQuestions questions;
    private final ServiceAnswers records;
    private final boolean bundle;
    private final boolean separate;
    private final Family v4 = new Family();
    private final Family v6 = new Family();

    private static final class Family {
        final long[] nextReply = new long[5];
        volatile int sent;
        volatile int errors;
        volatile int srv;
        volatile int txt;
        volatile int any;

        int due(int matches, long now, boolean separate) {
            if ((matches & MdnsQuestions.ASKED_SRV) != 0) srv++;
            if ((matches & MdnsQuestions.ASKED_TXT) != 0) txt++;
            if ((matches & MdnsQuestions.ASKED_ANY) != 0) any++;
            int eligible = answerMask(matches, separate);
            int due = 0;
            for (int i = 0; i < nextReply.length; i++) {
                int bit = 1 << i;
                if ((eligible & bit) != 0 && now >= nextReply[i]) {
                    nextReply[i] = now + TimeUnit.SECONDS.toNanos(1);
                    due |= bit;
                }
            }
            return due;
        }
    }

    // In the separate test, a TXT question must never reveal the endpoint via SRV.
    static int answerMask(int matches, boolean separate) {
        int mask = matches & (MdnsQuestions.BROWSE | MdnsQuestions.CONTROL);
        if (!separate) return mask | (matches & MdnsQuestions.RESOLVE);
        int details = MdnsQuestions.ASKED_SRV | MdnsQuestions.ASKED_TXT;
        return mask | ((matches & MdnsQuestions.ASKED_ANY) != 0 ? details : matches & details);
    }

    public StagedReceiver(String id, int port, boolean bundle, boolean separate) {
        hostname = "ad" + id.substring(0, 6);
        this.port = port;
        this.separate = separate;
        this.bundle = bundle && !separate;
        questions = new HotspotQuestions(new MdnsQuestions(id, hostname), this);
        records = new ServiceAnswers(id, hostname, port);
    }

    public void start(Runnable ready, Runnable failed) {
        new Thread(() -> questions.listen(ready, failed), "receiver-test-mdns").start();
    }

    @Override
    public void reply(MulticastSocket socket, NetworkInterface network, boolean ipv6, int matches) {
        Family family = ipv6 ? v6 : v4;
        int due = family.due(matches, System.nanoTime(), separate);
        if (due == 0) return;
        try {
            List<InetAddress> addresses = new ArrayList<>();
            for (InetAddress address : Collections.list(network.getInetAddresses())) {
                if ((address instanceof Inet4Address && address.isSiteLocalAddress())
                        || (address instanceof Inet6Address && address.isLinkLocalAddress())) {
                    addresses.add(address);
                }
            }
            byte[] packet = records.packet(due, addresses, bundle);
            InetAddress group = ipv6
                    ? Inet6Address.getByAddress(null, InetAddress.getByName("ff02::fb").getAddress(),
                            network.getIndex())
                    : InetAddress.getByName("224.0.0.251");
            socket.setNetworkInterface(network);
            socket.setTimeToLive(255);
            socket.send(new DatagramPacket(packet, packet.length, group, 5353));
            family.sent++;
        } catch (IOException | IllegalArgumentException | SecurityException error) {
            family.errors++;
        }
    }

    private static String row(boolean joined, HotspotQuestions.Counts counts, Family family) {
        if (!joined) return "Group unavailable";
        return "Browse " + counts.browse + " · Instance " + counts.resolve + " · Host " + counts.control
                + "\nSRV " + family.srv + " · TXT " + family.txt + " · ANY " + family.any
                + "\nSent " + family.sent + " · Errors " + family.errors;
    }

    public String status() {
        return "IPv4 · " + row(questions.joinedV4, questions.ipv4, v4)
                + "\nIPv6 · " + row(questions.joinedV6, questions.ipv6, v6)
                + "\nManual control only\nhttp://" + hostname + ".local:" + port + "/";
    }

    @Override
    public void close() {
        questions.close();
    }
}
