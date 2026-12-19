"""Offline USB frame checks with JDK 21, Python 3 and a C++20 compiler.

The upstream directory holds the unchanged frame and send_wire sources from
https://github.com/Curtion/esp32-airdrop/tree/fbd34ee698730a3b73a95ea89377de34869be11e/main
and the project's MIT license. Only the codecs run here. No USB control, radio
discovery, TLS negotiation or hardware transfer takes place.
"""
import pathlib
import plistlib
import subprocess
import tempfile


def main():
    folder = pathlib.Path(__file__).resolve().parent
    wire = subprocess.check_output(["java", "BridgeFixture.java"], cwd=folder)

    with tempfile.TemporaryDirectory() as build:
        decoder = pathlib.Path(build) / "decode"
        subprocess.run([
            "g++", "-std=c++20", "-O2", "-Wall", "-Wextra", "-o", decoder,
            "decode.cpp", "upstream/frame.cpp", "upstream/send_wire.cpp"
        ], cwd=folder, check=True)
        reply = subprocess.check_output([decoder], input=wire)
        ask = plistlib.loads(reply)
        file = ask["Files"][0]
        if (file["FileName"], file["FileSize"], ask["SenderComputerName"]) != ("café.txt", 8193, "AirDroid"):
            raise AssertionError("Unexpected /Ask file or sender metadata")
        print("PASS: 7 frames, 64-byte reads, 8193 bytes verified with CRC and contents")
        print("PASS: /Ask metadata matches the Java sample")
        print("SenderRecordData present in /Ask:", "SenderRecordData" in ask)
        corrupted = bytearray(wire)
        corrupted[199] ^= 1
        result = subprocess.run([decoder], input=corrupted, capture_output=True)
        if result.returncode != 2:
            raise AssertionError("Decoder did not report an invalid frame")
        print("PASS: corrupt frame rejected")


if __name__ == "__main__":
    main()
