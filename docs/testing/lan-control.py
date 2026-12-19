"""Publish a test service, or send a short known set of DNS-SD questions."""
import argparse
import ipaddress
import socket
import struct
import time


DESTINATION = ("224.0.0.251", 5353)


def name(labels):
    return b"".join(bytes([len(label)]) + label.encode("ascii")
                    for label in labels.split(".")) + b"\0"


def packet(address, ttl):
    def record(owner, kind, data, unique=True):
        record_class = 0x8001 if unique else 1
        return owner + struct.pack("!HHIH", kind, record_class, ttl, len(data)) + data

    service = name("_airdrop._tcp.local")
    instance = name("airdroid-v05-control._airdrop._tcp.local")
    host = name("airdroid-v05-control.local")
    return b"".join([
        struct.pack("!6H", 0, 0x8400, 0, 1, 0, 3),
        record(service, 12, instance, unique=False),
        record(instance, 33, struct.pack("!HHH", 0, 0, 9) + host),
        record(instance, 16, b"\0"),
        record(host, 1, socket.inet_aton(address)),
    ])


def questions():
    service = "_airdrop._tcp.local"
    instance = "airdroid-v05-control." + service
    return b"".join([
        struct.pack("!6H", 0, 0, 3, 0, 0, 0),
        name(service), struct.pack("!HH", 12, 1),
        name(instance), struct.pack("!HH", 33, 1),
        name("adcheck.local"), struct.pack("!HH", 1, 1),
    ])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--questions", action="store_true",
                        help="send three IPv4 packets for the picker test and exit")
    args = parser.parse_args()
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as advertiser:
        advertiser.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        advertiser.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_TTL, 255)
        advertiser.bind(("", 0 if args.questions else 5353))
        advertiser.connect(DESTINATION)
        address = advertiser.getsockname()[0]
        if not ipaddress.ip_address(address).is_private:
            raise SystemExit("Please use the laptop on the Reno hotspot.")
        if args.questions:
            for _ in range(3):
                advertiser.send(questions())
                time.sleep(1)
            print("Sent three IPv4 test packets, each with browse, resolve and control questions.")
            return
        try:
            announcement = packet(address, 6)
            print("Publishing airdroid-v05-control for 120 seconds. Ctrl+C stops it.", flush=True)
            for _ in range(60):
                advertiser.send(announcement)
                time.sleep(2)
        except KeyboardInterrupt:
            pass
        finally:
            advertiser.send(packet(address, 0))


if __name__ == "__main__":
    main()
