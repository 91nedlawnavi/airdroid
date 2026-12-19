package dev.airdroid.probe;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.util.List;

/** Receive standard DNS-SD questions on the Reno hotspot without running a browse ourselves. */
final class HotspotQuestions implements AutoCloseable {
    private static final int PORT = 5353;
    private volatile boolean closed;
    private volatile MulticastSocket socket;
    private final MdnsQuestions filter;
    private final Responder responder;
    volatile boolean joinedV4;
    volatile boolean joinedV6;

    interface Responder {
        void reply(MulticastSocket socket, NetworkInterface network, boolean v6, int matches);
    }

    HotspotQuestions() {
        this(MdnsQuestions.PASSIVE, null);
    }

    HotspotQuestions(MdnsQuestions filter, Responder responder) {
        this.filter = filter;
        this.responder = responder;
    }

    static final class Counts {
        volatile int browse;
        volatile int resolve;
        volatile int control;

        void record(int matches) {
            if ((matches & MdnsQuestions.BROWSE) != 0) browse++;
            if ((matches & MdnsQuestions.RESOLVE) != 0) resolve++;
            if ((matches & MdnsQuestions.CONTROL) != 0) control++;
        }
    }

    final Counts ipv4 = new Counts();
    final Counts ipv6 = new Counts();

    void listen(Runnable ready, Runnable failed) {
        listen("ap0", false, ready, failed);
    }

    void listen(String interfaceName, boolean ipv6Only, Runnable ready, Runnable failed) {
        try (MulticastSocket listener = new MulticastSocket(null)) {
            socket = listener;
            if (closed) return;
            NetworkInterface hotspot = NetworkInterface.getByName(interfaceName);
            if (hotspot == null) {
                failed.run();
                return;
            }
            List<InterfaceAddress> local = hotspot.getInterfaceAddresses();
            listener.setReuseAddress(true);
            listener.bind(new InetSocketAddress(PORT));
            joinedV4 = !ipv6Only && join(listener, hotspot, "224.0.0.251");
            joinedV6 = join(listener, hotspot, "ff02::fb");
            if (!joinedV4 && !joinedV6) {
                failed.run();
                return;
            }
            ready.run();
            byte[] bytes = new byte[9000];
            DatagramPacket packet = new DatagramPacket(bytes, bytes.length);
            while (!closed) {
                packet.setLength(bytes.length);
                listener.receive(packet);
                InetAddress source = packet.getAddress();
                if (ipv6Only && (!(source instanceof Inet6Address v6Source)
                        || !v6Source.isLinkLocalAddress()
                        || v6Source.getScopeId() != hotspot.getIndex())) continue;
                if (!onHotspot(source, local, hotspot.getIndex())) continue;
                int matches = filter.match(bytes, packet.getLength());
                if (matches == 0) continue;
                boolean v6 = source instanceof Inet6Address;
                (v6 ? ipv6 : ipv4).record(matches);
                if (responder != null) responder.reply(listener, hotspot, v6, matches);
            }
        } catch (IOException | SecurityException | IllegalArgumentException error) {
            if (!closed) failed.run();
        }
    }

    private static boolean join(MulticastSocket socket, NetworkInterface hotspot, String group) {
        try {
            socket.joinGroup(new InetSocketAddress(InetAddress.getByName(group), PORT), hotspot);
            return true;
        } catch (IOException | IllegalArgumentException error) {
            return false;
        }
    }

    // A wildcard mDNS socket can also see looped-back questions or other interfaces.
    static boolean onHotspot(InetAddress source, List<InterfaceAddress> local, int index) {
        if (source instanceof Inet6Address v6 && v6.getScopeId() != 0 && v6.getScopeId() != index) {
            return false;
        }
        byte[] remote = source.getAddress();
        boolean match = false;
        for (InterfaceAddress address : local) {
            if (source.equals(address.getAddress())) return false;
            byte[] own = address.getAddress().getAddress();
            int bits = address.getNetworkPrefixLength();
            if (own.length != remote.length || bits <= 0 || bits > own.length * 8) continue;
            int i = 0;
            while (bits > 0) {
                int mask = 0xff << Math.max(0, 8 - bits);
                if (((own[i] ^ remote[i]) & mask) != 0) break;
                bits -= 8;
                i++;
            }
            if (bits <= 0) match = true;
        }
        return match;
    }

    @Override
    public void close() {
        closed = true;
        MulticastSocket listener = socket;
        if (listener != null) listener.close();
    }
}
