package dev.airdroid.probe;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Short-lived records for just this foreground test receiver. */
final class ServiceAnswers {
    private static final String TYPE = "_airdrop._tcp.local";
    private static final int TTL = 10;
    private final String instance;
    private final String target;
    private final int port;
    private final int txtTtl;
    private final byte[] flags;

    ServiceAnswers(String id, String hostname, int port, int txtTtl, int flags) {
        instance = id + "." + TYPE;
        target = hostname + ".local";
        this.port = port;
        this.txtTtl = txtTtl;
        this.flags = ("flags=" + flags).getBytes(StandardCharsets.US_ASCII);
    }

    byte[] packet(int answers, int additional, List<InetAddress> addresses) throws IOException {
        ByteArrayOutputStream records = new ByteArrayOutputStream();
        DataOutputStream data = new DataOutputStream(records);
        int count = writeRecords(data, answers, addresses);
        if (count == 0) throw new IOException("No eligible test records");
        int extra = writeRecords(data, additional & ~answers, addresses);
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(result);
        out.writeShort(0);
        out.writeShort(0x8400);
        out.writeShort(0);
        out.writeShort(count);
        out.writeShort(0);
        out.writeShort(extra);
        records.writeTo(result);
        return result.toByteArray();
    }

    private int writeRecords(DataOutputStream answers, int matches, List<InetAddress> addresses)
            throws IOException {
        int count = 0;
        if ((matches & MdnsQuestions.BROWSE) != 0) {
            record(answers, TYPE, 12, name(instance));
            count++;
        }
        if ((matches & MdnsQuestions.ASKED_SRV) != 0) {
            ByteArrayOutputStream srv = new ByteArrayOutputStream();
            DataOutputStream data = new DataOutputStream(srv);
            data.writeShort(0);
            data.writeShort(0);
            data.writeShort(port);
            data.write(name(target));
            record(answers, instance, 33, srv.toByteArray());
            count++;
        }
        if ((matches & MdnsQuestions.ASKED_TXT) != 0) {
            ByteArrayOutputStream txt = new ByteArrayOutputStream();
            txt.write(flags.length);
            txt.write(flags);
            record(answers, instance, 16, txt.toByteArray());
            count++;
        }
        if ((matches & MdnsQuestions.CONTROL) != 0) {
            for (InetAddress address : addresses) {
                byte[] raw = address.getAddress();
                record(answers, target, raw.length == 4 ? 1 : 28, raw);
                count++;
            }
        }
        return count;
    }

    private static byte[] name(String value) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (String label : value.split("\\.")) {
            byte[] bytes = label.getBytes(StandardCharsets.US_ASCII);
            if (bytes.length == 0 || bytes.length > 63) throw new IOException("Invalid DNS label");
            out.write(bytes.length);
            out.write(bytes);
        }
        out.write(0);
        return out.toByteArray();
    }

    private void record(DataOutputStream out, String owner, int type, byte[] data)
            throws IOException {
        out.write(name(owner));
        out.writeShort(type);
        out.writeShort(type == 12 ? 1 : 0x8001);
        out.writeInt(type == 16 ? txtTtl : TTL);
        out.writeShort(data.length);
        out.write(data);
    }
}
