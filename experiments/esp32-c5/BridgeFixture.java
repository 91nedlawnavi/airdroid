import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;

/** Offline USB v2 fixtures for Curtion/esp32-airdrop. No USB or radio access. */
class BridgeFixture {
    static final int HELLO = 0x02;
    static final int SEND_START = 0x30;
    static final int SEND_DATA = 0x33;
    static final int SEND_END = 0x34;
    static final int MAX_PAYLOAD = 4096;

    static ByteBuffer littleEndian(int length) {
        return ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN);
    }

    static void emit(int type, int id, byte[] payload) throws IOException {
        if (payload.length > MAX_PAYLOAD) {
            throw new IllegalArgumentException("Frame exceeds the USB payload limit");
        }
        ByteBuffer frame = littleEndian(16 + payload.length);
        frame.put(new byte[] {0, 'A', 'D', (byte) 0xff});
        frame.put((byte) type).put((byte) 0).putShort((short) payload.length).putInt(id);
        CRC32 crc = new CRC32();
        crc.update(frame.array(), 0, 12);
        crc.update(payload);
        frame.putInt((int) crc.getValue()).put(payload);
        System.out.write(frame.array());
    }

    public static void main(String[] args) throws IOException {
        // Fixed vectors for the decoder. A live client must wait for acknowledgments,
        // device selection, recipient consent and credits before streaming any bytes.
        emit(HELLO, 1, new byte[] {2, 0, 0, 0});
        emit(HELLO, 2, new byte[] {2, 1, 2, 0});
        byte[] examplePeer = {2, 0, 0, 0, 0, 1};
        byte[] name = "café.txt".getBytes(StandardCharsets.UTF_8);
        int size = 8193;
        ByteBuffer start = littleEndian(18 + name.length);
        start.put(examplePeer).putShort((short) 0).putLong(size);
        start.putShort((short) name.length).put(name);
        emit(SEND_START, 3, start.array());
        CRC32 fileCrc = new CRC32();
        for (int offset = 0; offset < size; offset += MAX_PAYLOAD) {
            byte[] data = new byte[Math.min(size - offset, MAX_PAYLOAD)];
            for (int i = 0; i < data.length; i++) {
                data[i] = (byte) ('A' + (offset + i) % 26);
            }
            fileCrc.update(data);
            emit(SEND_DATA, 3, data);
        }
        emit(SEND_END, 3, littleEndian(12).putLong(size).putInt((int) fileCrc.getValue()).array());
        System.out.flush();
    }
}
