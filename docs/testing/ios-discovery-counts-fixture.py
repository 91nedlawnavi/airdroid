"""Offline checks for the local iOS diagnostic counters."""
from collections import Counter
from pathlib import Path
import runpy


helper = runpy.run_path(str(Path(__file__).with_name("ios-discovery-counts.py")))
counts = Counter()
for line in [
    b"[connected:private-id]",
    b"phone other[9] AirDrop ignored en0 for sharingd[1]",
    b"phone sharingd(Sharing)[123] Bonjour ignored non-AWDL interface en0 private-host",
    b"phone sharingd[123] AirDrop rejected TXT flags",
    b"phone sharingd[123] validAirDropInterface: awdl0",
    b"phone sharingd[123] AirDrop resolve via SRV",
    b"phone sharingd[123] unrelated invalid interface",
    b"phone mDNSResponder[456] AirDrop invalid en0",
    b"phone mDNSResponder[456] _airdrop._tcp TXT record",
    b"phone AirDropUIService[2] Browse",
]:
    helper["count"](line, counts)

assert counts["connected"] == 1 and counts["lines"] == 9 and counts["mentions"] == 9
assert counts["sharingd"] == 5 and counts["mDNSResponder"] == 2 and counts["AirDropUI"] == 1
assert counts["resolve"] == 2 and counts["Bonjour"] == 2
assert all(counts[key] == 1 for key in helper["SIGNALS"])
output = helper["summary"]("Picker", counts)
assert "private" not in output and "123" not in output and "phone" not in output
print("iOS counter checks passed.")
