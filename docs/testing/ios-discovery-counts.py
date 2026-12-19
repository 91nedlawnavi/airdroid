"""Count discovery terms in local iOS diagnostics. Never emit or save a log line."""
import argparse
from collections import Counter
import re
import shutil
import subprocess
import threading
import time


TOPICS = {
    "AirDrop": rb"airdrop",
    "Bonjour": rb"bonjour|_airdrop\._tcp|mdns",
    "AWDL": rb"awdl|wireless direct link",
}
DETAILS = {
    "browse": rb"brows",
    "resolve": rb"resolv|srv record|txt record",
    "discover": rb"discover",
    "connect": rb"connect",
    "interface": rb"interface|infrastructure",
    "exclusion": rb"ignor|filter|reject|invalid|unsupported|not supported|skipp",
}
IDLE_SECONDS = 10
PICKER_SECONDS = 50


def count(line, counts):
    """Return only counts keyed by constants, even for untrusted message contents."""
    line = line.lower()
    if b"sharingd" in line:
        counts["sharingd"] += 1
    elif b"mdnsresponder" in line:
        counts["mDNSResponder"] += 1
        if b"_airdrop._tcp" not in line:
            return
    elif b"airdropui" in line:
        counts["AirDropUI"] += 1
    else:
        return
    topics = [key for key, pattern in TOPICS.items() if re.search(pattern, line)]
    if not topics:
        return
    counts.update(topics)
    counts.update(key for key, pattern in DETAILS.items() if re.search(pattern, line))


def summary(label, counts):
    keys = ["sharingd", "mDNSResponder", "AirDropUI", *TOPICS, *DETAILS]
    return label + "  " + "  ".join(f"{key}={counts[key]}" for key in keys)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--relay", action="store_true",
                        help="use the legacy syslog relay and include DNS and AirDrop UI counters")
    args = parser.parse_args()
    if not shutil.which("idevicesyslog"):
        raise SystemExit("Install libimobiledevice tools first.")
    windows = [Counter(), Counter()]
    command = ["idevicesyslog", "-x", "--no-colors", "-p", "sharingd"]
    if args.relay:
        command[-1] = "sharingd|mDNSResponder|AirDropUI|AirDropUIService"
        command.append("--syslog-relay")
    with subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL) as relay:
        print("Keep the iPhone picker closed for 10 seconds.", flush=True)
        start = time.monotonic()
        cue = threading.Timer(IDLE_SECONDS, print, args=[
            "Tap Answer picker in stages on the Reno, then open Share → AirDrop on the iPhone."
        ], kwargs={"flush": True})
        deadline = threading.Timer(IDLE_SECONDS + PICKER_SECONDS, relay.terminate)
        hard_stop = threading.Timer(IDLE_SECONDS + PICKER_SECONDS + 3, relay.kill)
        cue.start()
        deadline.start()
        hard_stop.start()
        try:
            for line in relay.stdout:
                elapsed = time.monotonic() - start
                if elapsed >= IDLE_SECONDS + PICKER_SECONDS:
                    break
                count(line, windows[int(elapsed >= IDLE_SECONDS)])
        except KeyboardInterrupt:
            print("Stopped early.")
        finally:
            cue.cancel()
            deadline.cancel()
            hard_stop.cancel()
            if relay.poll() is None:
                relay.terminate()
                try:
                    relay.wait(timeout=2)
                except subprocess.TimeoutExpired:
                    relay.kill()
    if time.monotonic() - start < IDLE_SECONDS + PICKER_SECONDS - 1:
        print("Short run. Check the USB connection, pairing and idevicesyslog version.")
    print(summary("Closed", windows[0]))
    print(summary("Picker", windows[1]))
    print("Counts describe log wording only. Zero can mean unavailable or redacted diagnostics.")


if __name__ == "__main__":
    main()
