package dev.airdroid.probe;

import java.io.IOException;
import java.net.Inet6Address;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/** Desktop comparison using an existing AWDL link. Never configures a radio. */
public final class AwdlControl {
    private static final String LINK = "awdl0";
    private static final int PORT = 8770;

    public static void main(String[] args) {
        if (args.length > 1 || (args.length == 1 && !args[0].equals("full"))) {
            System.err.println("Usage: java -jar awdl-control.jar [full]");
            System.exit(2);
        }
        try {
            NetworkInterface link = NetworkInterface.getByName(LINK);
            Inet6Address local = link == null || !link.isUp() ? null : link.inetAddresses()
                    .filter(Inet6Address.class::isInstance).map(Inet6Address.class::cast)
                    .filter(Inet6Address::isLinkLocalAddress)
                    .findFirst().orElse(null);
            if (local == null) {
                System.err.println("An active awdl0 with a link-local IPv6 address is required.");
                System.exit(1);
            }
            listen(local, args.length == 0 ? StagedReceiver.Mode.SEPARATE : StagedReceiver.Mode.COMPLETE);
        } catch (IOException | SecurityException failure) {
            System.err.println("Check awdl0, TCP 8770 and UDP 5353. Test failed: "
                    + failure.getClass().getSimpleName());
            System.exit(1);
        }
    }

    private static void listen(Inet6Address local, StagedReceiver.Mode mode) throws IOException {
        String id = String.format(Locale.ROOT, "%012x", ThreadLocalRandom.current().nextLong(1L << 48));
        try (ServerSocket server = new ServerSocket(PORT, 1, local);
             StagedReceiver receiver = new StagedReceiver(id, PORT, mode, 10, 137)) {
            server.setSoTimeout(90_000);
            receiver.startIpv6(LINK, local, () -> System.out.println("Listening on awdl0 (" + mode
                    + "). Open Share → AirDrop now."), () -> {
                System.err.println("mDNS unavailable on awdl0.");
                try {
                    server.close();
                } catch (IOException ignored) {
                    // The accept deadline also ends the test.
                }
            });
            try (Socket client = server.accept()) {
                System.out.println("Accepted TCP on awdl0. Closing without reading data.");
            } catch (SocketTimeoutException timeout) {
                System.out.println("No TCP connection in 90 seconds.");
            } finally {
                System.out.println(receiver.counts());
            }
        }
    }
}
