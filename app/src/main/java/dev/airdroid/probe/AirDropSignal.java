package dev.airdroid.probe;

final class AirDropSignal {
    static final int APPLE_COMPANY_ID = 0x004c;
    static final int TAG_LENGTH = 3;
    static final int VERSION_UNAVAILABLE = -1;
    private static final byte MESSAGE_TYPE = 0x05;
    private static final byte MESSAGE_LENGTH = 0x12;
    private static final int PAYLOAD_LENGTH = 2 + MESSAGE_LENGTH;
    private static final int VERSION_OFFSET = 10;

    private AirDropSignal() {}

    static byte[] header() {
        return new byte[] {MESSAGE_TYPE, MESSAGE_LENGTH};
    }

    static byte[] baseline() {
        byte[] payload = new byte[PAYLOAD_LENGTH];
        payload[0] = MESSAGE_TYPE;
        payload[1] = MESSAGE_LENGTH;
        return payload;
    }

    // Anonymous v3 layout from Owly's Bluetooth wake specification.
    static byte[] anonymousV3(byte[] tag) {
        if (tag.length != TAG_LENGTH) {
            throw new IllegalArgumentException("Expected a three-byte AirDrop tag");
        }
        byte[] payload = baseline();
        payload[2] = 0x40;
        System.arraycopy(tag, 0, payload, 3, TAG_LENGTH);
        payload[VERSION_OFFSET] = 3;
        return payload;
    }

    static int readVersion(byte[] payload) {
        if (payload == null || payload.length < PAYLOAD_LENGTH
                || payload[0] != MESSAGE_TYPE || payload[1] != MESSAGE_LENGTH) {
            return VERSION_UNAVAILABLE;
        }
        return Byte.toUnsignedInt(payload[VERSION_OFFSET]);
    }
}
