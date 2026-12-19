package dev.airdroid.probe;

/** Classify mDNS query datagrams without extracting any host or instance names. */
final class MdnsQuestions {
    static final int BROWSE = 1;
    static final int RESOLVE = 2;
    static final int CONTROL = 4;
    static final int ASKED_SRV = 8;
    static final int ASKED_TXT = 16;
    static final int ASKED_ANY = 32;

    private static final int A = 1, PTR = 12, TXT = 16, AAAA = 28, SRV = 33, ANY = 255;
    private static final String[] SERVICE = {"_airdrop", "_tcp", "local"};
    static final MdnsQuestions PASSIVE = new MdnsQuestions(null, "adcheck");

    private final String[] host;
    private final String[] serviceId;

    MdnsQuestions(String instance, String hostname) {
        host = new String[]{hostname, "local"};
        serviceId = instance == null ? null : new String[]{instance};
    }

    static int classify(byte[] packet, int length) {
        return PASSIVE.match(packet, length);
    }

    int match(byte[] packet, int length) {
        if (length < 12 || length > packet.length || (packet[2] & 0xf8) != 0) {
            return 0; // Ignore responses and nonstandard opcodes.
        }
        int count = word(packet, 4);
        int matches = 0;
        int offset = 12;
        for (int q = 0; q < count; q++) {
            int cursor = offset;
            int resume = -1;
            int labels = 0;
            int expanded = 1; // Root label.
            boolean browse = true, instance = true, control = true;
            for (int steps = 0; ; steps++) {
                if (cursor >= length || steps >= 128) return 0;
                int size = packet[cursor++] & 0xff;
                if (size == 0) break;
                if ((size & 0xc0) == 0xc0) {
                    if (cursor >= length) return 0;
                    int pointer = ((size & 0x3f) << 8) | (packet[cursor++] & 0xff);
                    if (pointer < 12 || pointer >= offset) return 0;
                    if (resume == -1) resume = cursor;
                    cursor = pointer;
                    continue;
                }
                expanded += size + 1;
                if (size > 63 || expanded > 255 || cursor + size > length) return 0;
                browse &= matchesLabel(packet, cursor, size, SERVICE, labels);
                instance &= labels == 0
                        ? serviceId == null || matchesLabel(packet, cursor, size, serviceId, 0)
                        : matchesLabel(packet, cursor, size, SERVICE, labels - 1);
                control &= matchesLabel(packet, cursor, size, host, labels);
                cursor += size;
                labels++;
            }
            offset = resume == -1 ? cursor : resume;
            if (offset + 4 > length) return 0;
            int type = word(packet, offset);
            int queryClass = word(packet, offset + 2) & 0x7fff; // Mask the unicast-response bit.
            offset += 4;
            if (queryClass != 1 && queryClass != ANY) continue;
            if (browse && labels == SERVICE.length && (type == PTR || type == ANY)) {
                matches |= BROWSE;
            }
            if (instance && labels == SERVICE.length + 1 && (type == SRV || type == TXT || type == ANY)) {
                matches |= RESOLVE;
                matches |= type == SRV ? ASKED_SRV : type == TXT ? ASKED_TXT : ASKED_ANY;
            }
            if (control && labels == host.length && (type == A || type == AAAA || type == ANY)) {
                matches |= CONTROL;
            }
        }
        return matches;
    }

    private static boolean matchesLabel(byte[] packet, int offset, int size, String[] name, int index) {
        if (index >= name.length || name[index].length() != size) return false;
        for (int i = 0; i < size; i++) {
            int c = packet[offset + i] & 0xff;
            if (c >= 'A' && c <= 'Z') c += 'a' - 'A';
            if (c != name[index].charAt(i)) return false;
        }
        return true;
    }

    private static int word(byte[] data, int offset) {
        return ((data[offset] & 0xff) << 8) | (data[offset + 1] & 0xff);
    }
}
