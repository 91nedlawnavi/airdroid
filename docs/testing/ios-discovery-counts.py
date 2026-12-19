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
# Only same-line matches in sharingd. Keep the older, broader counters comparable.
INTERFACE = rb"interface|infrastructure|\ben0\b|\bawdl0?\b|wireless direct link"
EXCLUDED = (rb"ignor|reject|invalid|unsupported|not supported|skipp|exclud|"
            rb"discard|dropped|not valid|not allowed|disallow|denied|filtered out")
SIGNALS = ["nonAWDL", "interfaceCheck", "interface+exclusion", "en0+exclusion",
           "AWDL+exclusion", "TXT+exclusion", "flags+exclusion", "AirDrop+resolve"]
IDLE_SECONDS = 10
PICKER_SECONDS = 50


def sharing_signals(line, counts):
    # A process can log about many services. Require a discovery term on that
    # same line and never forward a substring, address or service identifier.
    if not re.search(rb"airdrop|bonjour|awdl|wireless direct link", line):
        return
    if re.search(rb"\b(?:non|not)[ -]+(?:an? )?awdl", line):
        counts["nonAWDL"] += 1
    if b"validairdropinterface" in line:
        counts["interfaceCheck"] += 1
    if b"airdrop" in line and re.search(rb"resolv|\bsrv\b", line):
        counts["AirDrop+resolve"] += 1
    if not re.search(EXCLUDED, line):
        return
    for key, pattern in (("interface", INTERFACE), ("en0", rb"\ben0\b"),
                         ("AWDL", TOPICS["AWDL"]), ("TXT", rb"txt"), ("flags", rb"flags?")):
        if re.search(pattern, line):
            counts[key + "+exclusion"] += 1


def count(line, counts):
    """Return only counts keyed by constants, even for untrusted message contents."""
    line = line.lower()
    if line.startswith(b"[connected:"):
        counts["connected"] += 1
        return
    counts["lines"] += 1
    if re.search(rb"sharingd|mdnsresponder|airdropui", line):
        counts["mentions"] += 1
    # Match a process prefix, not a message from a different service that
    # mentions one of these processes. Relay prefixes may include a library.
    process = re.search(rb"\b([a-z0-9_-]+)(?:\([^\n)]*\))?\[\d+\]", line)
    if not process:
        return
    if process[1] == b"sharingd":
        counts["sharingd"] += 1
        sharing_signals(line, counts)
    elif process[1] == b"mdnsresponder":
        counts["mDNSResponder"] += 1
        if b"_airdrop._tcp" not in line:
            return
    elif process[1] in (b"airdropui", b"airdropuiservice"):
        counts["AirDropUI"] += 1
    else:
        return
    topics = [key for key, pattern in TOPICS.items() if re.search(pattern, line)]
    if not topics:
        return
    counts.update(topics)
    counts.update(key for key, pattern in DETAILS.items() if re.search(pattern, line))


def summary(label, counts):
    keys = ["connected", "lines", "mentions", "sharingd", "mDNSResponder", "AirDropUI", *TOPICS, *DETAILS]
    totals = "  ".join(f"{key}={counts[key]}" for key in keys)
    signals = "  ".join(f"{key}={counts[key]}" for key in SIGNALS)
    return f"{label}  {totals}\n{label} sharingd  {signals}"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--relay", action="store_true",
                        help="use the legacy syslog relay and include DNS and AirDrop UI counters")
    args = parser.parse_args()
    if not shutil.which("idevicesyslog"):
        raise SystemExit("Install libimobiledevice tools first.")
    windows = [Counter(), Counter()]
    command = ["idevicesyslog", "-x", "--no-colors"]
    if args.relay:
        # Count the feed before filtering. Some paired devices produce no
        # lines at all with the relay's own process filter enabled.
        command.append("--syslog-relay")
    else:
        command.extend(["-p", "sharingd"])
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
    if not windows[1]["sharingd"]:
        print("Missing sharingd sample during picker window. Interface decision unknown.")
    print("Counts describe log wording only. Zero can mean unavailable or redacted diagnostics.")


if __name__ == "__main__":
    main()
