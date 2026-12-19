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
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static dev.airdroid.probe.MdnsQuestions.*;

public final class StagedReceiver implements AutoCloseable, HotspotQuestions.Responder {
    public enum Mode { SEPARATE, TOGETHER, BUNDLE, COMPLETE }

    private static final int DETAILS = ASKED_SRV | ASKED_TXT;
    private static final int[] GROUPS = { BROWSE, ASKED_SRV, ASKED_TXT, CONTROL };
    private final String hostname;
    private final int port;
    private final HotspotQuestions questions;
    private final ServiceAnswers records;
    private final Mode mode;
    private final Family v4 = new Family();
    private final Family v6 = new Family();
    private final TxtTiming timing = new TxtTiming();
    private Inet6Address boundAddress;

    // The same answer can reach both IP stacks. Measure from the latest successful
    // TXT send on either family, ignoring near-simultaneous questions in a burst.
    static final class TxtTiming {
        private long lastSent;
        private boolean pending;
        private int samples;
        volatile int sends;
        volatile String gaps = "";

        void sent(long now) {
            lastSent = now;
            pending = true;
            sends++;
        }

        void question(long now) {
            long delay = now - lastSent;
            if (!pending || delay < TimeUnit.MILLISECONDS.toNanos(500) || samples >= 10) return;
            pending = false;
            gaps += String.format(Locale.ROOT, " %.1f", delay / 1_000_000_000.0);
            samples++;
        }
    }

    static final class Family {
        private final long[] lastSent = new long[GROUPS.length];
        private int sentMask;
        volatile int sent;
        volatile int errors;
        volatile int srv;
        volatile int txt;
        volatile int any;

        int due(int matches, long now) {
            if ((matches & ASKED_SRV) != 0) srv++;
            if ((matches & ASKED_TXT) != 0) txt++;
            if ((matches & ASKED_ANY) != 0) any++;
            int due = BROWSE | DETAILS | CONTROL;
            for (int i = 0; i < lastSent.length; i++) {
                int bit = GROUPS[i];
                if ((sentMask & bit) != 0 && now - lastSent[i] < TimeUnit.SECONDS.toNanos(1)) {
                    due &= ~bit;
                }
            }
            return due;
        }

        void sent(int mask, long now) {
            sentMask |= mask;
            for (int i = 0; i < lastSent.length; i++) {
                if ((mask & GROUPS[i]) != 0) lastSent[i] = now;
            }
            sent++;
        }
    }

    static int answerMask(int matches, Mode mode) {
        int mask = matches & (BROWSE | CONTROL);
        boolean together = mode == Mode.TOGETHER || mode == Mode.BUNDLE;
        if ((matches & ASKED_ANY) != 0 || (together && (matches & RESOLVE) != 0)) {
            return mask | DETAILS;
        }
        return mask | (matches & DETAILS);
    }

    static int additionalMask(int answers, Mode mode) {
        if (mode == Mode.COMPLETE && (answers & (BROWSE | DETAILS)) != 0) {
            // RFC 6763 section 12.1: offer the endpoint on the first browse.
            return (DETAILS | CONTROL) & ~answers;
        }
        return mode == Mode.BUNDLE && (answers & ASKED_SRV) != 0 ? CONTROL & ~answers : 0;
    }

    public StagedReceiver(String id, int port, Mode mode, int txtTtl, int flags) {
        hostname = "ad" + id.substring(0, 6);
        this.port = port;
        this.mode = mode;
        questions = new HotspotQuestions(new MdnsQuestions(id, hostname), this);
        records = new ServiceAnswers(id, hostname, port, txtTtl, flags);
    }

    public void start(Runnable ready, Runnable failed) {
        new Thread(() -> questions.listen(ready, failed), "receiver-test-mdns").start();
    }

    void startIpv6(String interfaceName, Inet6Address local, Runnable ready, Runnable failed) {
        // Unlike the Android wildcard listener, the desktop control binds one address.
        boundAddress = local;
        new Thread(() -> questions.listen(interfaceName, true, ready, failed), "receiver-ipv6").start();
    }

    private List<InetAddress> addresses(NetworkInterface network) {
        if (boundAddress != null) return Collections.singletonList(boundAddress);
        List<InetAddress> addresses = new ArrayList<>();
        for (InetAddress address : Collections.list(network.getInetAddresses())) {
            if ((address instanceof Inet4Address && address.isSiteLocalAddress())
                    || (address instanceof Inet6Address && address.isLinkLocalAddress())) {
                addresses.add(address);
            }
        }
        return addresses;
    }

    @Override
    public void reply(MulticastSocket socket, NetworkInterface network, boolean ipv6, int matches) {
        Family family = ipv6 ? v6 : v4;
        long now = System.nanoTime();
        if ((matches & ASKED_TXT) != 0) timing.question(now);
        int due = family.due(matches, now);
        int answers = answerMask(matches, mode) & due;
        if (answers == 0) return;
        int additional = additionalMask(answers, mode) & due;
        try {
            byte[] packet = records.packet(answers, additional, addresses(network));
            InetAddress group = ipv6
                    ? Inet6Address.getByAddress(null, InetAddress.getByName("ff02::fb").getAddress(),
                            network.getIndex())
                    : InetAddress.getByName("224.0.0.251");
            socket.setNetworkInterface(network);
            socket.setTimeToLive(255);
            socket.send(new DatagramPacket(packet, packet.length, group, 5353));
            long sentAt = System.nanoTime();
            family.sent(answers | additional, sentAt);
            if (((answers | additional) & ASKED_TXT) != 0) timing.sent(sentAt);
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

    String counts() {
        return "IPv4 · " + row(questions.joinedV4, questions.ipv4, v4)
                + "\nIPv6 · " + row(questions.joinedV6, questions.ipv6, v6)
                + "\nTXT sent " + timing.sends + " · Next TXT after (s)" + timing.gaps;
    }

    public String status() {
        return counts() + "\nManual control only\nhttp://" + hostname + ".local:" + port + "/";
    }

    @Override
    public void close() {
        questions.close();
    }
}
