# v0.6 AirDrop picker test

When an iPhone opens the AirDrop picker, can a regular Android app see it asking for recipients on the hotspot? [v0.5](bluetooth-comparison.md) tested service announcements and incoming TCP connections. This test listens for discovery questions on the same interface while checking for the picker's Bluetooth signal.

## Run on the Reno14

1. Use the [build instructions](../../README.md#build-and-install). For an existing bench install, build with `./gradlew -I docs/testing/bench.init.gradle :app:assembleDebug`. The debug suffix stays `.ad5` to update that installation with the same key.
2. Leave the Reno14 hotspot active. Connect the iPhone to it, unlock both phones, and turn on Bluetooth. Stop other AirDrop tests on the hotspot. Keep the iPhone picker closed.
3. In the Android probe, tap **Compare picker signals** and allow Bluetooth scanning if prompted. Confirm which groups are listening. For the control, enter `http://adcheck.local/` in iPhone Safari. There is no server at that test name. A page error is expected. Check **Control** on the Reno. Leave the picker closed and record the Bluetooth status.
4. Start a fresh comparison and wait a few seconds. Open **Share → AirDrop** on the iPhone, leave the picker open without selecting anyone, and record the Bluetooth version and both rows of counts when the run ends. Close the picker before repeating.
5. For an independent IPv4 control, start another comparison with the picker closed. Run `python3 docs/testing/lan-control.py --questions` on a laptop using the hotspot for multicast. It sends three packets one second apart with one question in each category. A clean run with all packets delivered gives three for each IPv4 count. Running without the flag publishes the older synthetic service and does not exercise this test.

Each comparison ends after 90 seconds, when stopped manually, or when the app leaves the foreground. Bluetooth scanning stops on the first matching announcement. The mDNS listener stays active for the rest of the comparison. No Wi-Fi Direct session or Bluetooth advertisement starts.

## Read the results

The probe joins the IPv4 and IPv6 mDNS groups on `ap0`, the Reno14 hotspot interface. It checks source prefixes against that interface and ignores the Reno’s own addresses. A failed group join is labeled **Group unavailable**. A successful join by itself gives no evidence that packets reach the app. Run the controls first.

| Count | Question in a received mDNS query |
| --- | --- |
| Browse | PTR or ANY for `_airdrop._tcp.local.` |
| Resolve | SRV, TXT or ANY for one instance under `_airdrop._tcp.local.` |
| Control | A, AAAA or ANY for `adcheck.local.` |

The [parser](../../shared/mdns/src/main/java/dev/airdroid/probe/MdnsQuestions.java) counts each matching datagram once per category, even if it contains several relevant questions. An IPv4 packet can contain an AAAA question and vice versa. The row identifies the transport. A repeated lookup can increment the same counter several times. The app neither stores peer identifiers nor attributes packets to a device. Run comparisons away from other active AirDrop users.

The counters exclude responses. Cached records, packet loss and requests on other interfaces can all produce a zero count. This listener has no access to Apple Wireless Direct Link (AWDL). The Bluetooth result shows that a matching announcement reached Android. A file transfer requires a separate connection and an acceptance prompt.

## Reno14 and iPhone 13 mini test log

Tested December 19, 2026 UTC on the OPPO Reno14 5G (CPH2737, Android 16, ColorOS 16.1.0) and iPhone 13 mini (iOS 26.5.2). The Reno14 hosted the active hotspot throughout. The iPhone operator reported **Receiving Off** while using the sender picker. No synthetic publisher or question generator ran during either window.

| 90-second window | Bluetooth result | IPv4 browse / resolve / control | IPv6 browse / resolve / control |
| --- | --- | --- | --- |
| Picker closed, Safari control | No match | 0 / 0 / 4 | 0 / 0 / 4 |
| Opened Share → AirDrop during the run | Version 3 | 4 / 0 / 1 | 5 / 0 / 1 |

The second run already showed one control packet per family at eight seconds. At 26 seconds it still had no AirDrop questions or Bluetooth match. By 41 seconds the probe showed Bluetooth v3 and two AirDrop browse packets per family. The timing links the searches to opening the picker. The counters cannot identify the sender. No receiver was advertised in these runs, so no instance lookup was expected.

## Staged receiver results

The [separate receiver](../../experiments/README.md#staged-replies-on-the-reno-hotspot) generated a fresh 12-hex-digit instance and listened on port 8770 for each trial. It supplied the instance name only in response to a browse. The native picker trials used **Receiving Off** on the iPhone unless otherwise indicated. The rows below are counts of matching datagrams, grouped by the IP version of the incoming packet.

| Run | IP | Browse | Exact instance | Host | Replies sent | TCP |
| --- | --- | ---: | ---: | ---: | ---: | --- |
| Staged, receiver 0.2 | v4 | 6 | 3 | 0 | 6 | None in 90 s |
| Staged, receiver 0.2 | v6 | 5 | 4 | 0 | 7 | None in 90 s |
| Include addresses, receiver 0.3 | v4 | 15 | 7 | 2 | 18 | None in 90 s |
| Include addresses, receiver 0.3 | v6 | 9 | 1 | 0 | 8 | None in 90 s |
| Repeat with iPhone paired by USB, receiver 0.3 | v4 | 23 | 13 | 1 | 26 | None in 90 s |
| Repeat with iPhone paired by USB, receiver 0.3 | v6 | 13 | 4 | 0 | 12 | None in 90 s |
| Separate TXT and SRV, receiver 0.4 | v4 | 19 | 16 | 0 | 26 | None in 90 s |
| Separate TXT and SRV, receiver 0.4 | v6 | 10 | 6 | 0 | 13 | None in 90 s |
| Separate TXT and SRV, **Everyone for 10 Minutes**, receiver 0.4 | v4 | 17 | 10 | 0 | 22 | None in 90 s |
| Separate TXT and SRV, **Everyone for 10 Minutes**, receiver 0.4 | v6 | 8 | 1 | 0 | 8 | None in 90 s |
| Separate Safari control, receiver 0.3 | v4 | 0 | 0 | 1 | 1 | Accepted in 31.9 s across both families |
| Separate Safari control, receiver 0.3 | v6 | 0 | 0 | 1 | 1 | Same connection |

The first run started with the picker already open. No questions appeared through 47.5 seconds. After closing and reopening the picker, both families had browse and instance requests by 53.5 seconds. A fresh opening matters for reproducing the result.

The 0.3 receiver tracked question types. All eight instance packets in the first run and all 17 on the repeat contained TXT questions. None contained SRV or ANY questions for that instance. The receiver returned SRV together with TXT and included the address records. A client could learn the endpoint without a separate SRV query. Two packets in the first run and one on the repeat asked for the random hostname over IPv4. They could be cache refreshes. The app saw no send errors. There is no evidence of a native TCP session or a transfer. The different timing and receiver versions prevent attributing the count change to the checkbox alone.

**Separating TXT and SRV.** Receiver 0.4 withheld the endpoint until a client explicitly asked for SRV or ANY. With Receiving Off, the exact instance drew 22 packets with TXT questions. With Everyone for 10 Minutes it drew 11. Neither run saw SRV, ANY or hostname questions. The iPhone operator confirmed that no recipient appeared in the Everyone run. The experiments saw a client seek the metadata for each fresh receiver without progressing to a request for its host and port. They cannot show why the client stopped or whether a particular TXT answer arrived. The trials had different picker timing, so the count difference alone says little about the visibility setting.

**Manual control.** An earlier window expired without a confirmed Safari attempt. In the completed control, the operator entered the new hostname in Safari. The listener accepted one TCP connection and did not record the connection’s address family or client. The elapsed time includes typing. Together, the controls show that a client could learn the name, request details and reach a socket on this hotspot. They leave the native picker’s eligibility and transport decisions open.

## TXT refresh and first browse replies

On December 19, 2026 UTC we tested [receiver 0.5](../../experiments/README.md#staged-replies-on-the-reno-hotspot) on the same Reno14 hotspot and iPhone 13 mini, starting from [`72be507`](https://github.com/91nedlawnavi/airdroid/commit/72be50762ad88d6ffe3df9916e32a0d79c560e34). The iPhone was sending with **Receiving Off**. The receiver ran on TCP port 8770. Each 90-second window used a new instance and host. We opened the picker after starting the receiver and closed it between trials. Counts are datagrams, shown as **IPv4 / IPv6**. Each exact instance question was for TXT. The SRV, instance ANY and local send error counters stayed at zero.

| Reply mode | TXT lifetime | flags | Browse | TXT | Host | Sent | TCP |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | --- |
| Separate | 10 s | 137 | 12 / 6 | 7 / 1 | 0 / 0 | 16 / 6 | No connection observed¹ |
| Separate | 30 s | 137 | 16 / 8 | 4 / 2 | 0 / 0 | 14 / 9 | None |
| Full details with browse | 10 s | 137 | 16 / 8 | 9 / 1 | 6 / 0 | 25 / 8 | None |
| Full details with browse | 10 s | 1019 | 14 / 7 | 8 / 2 | 4 / 0 | 16 / 7 | None |

¹ The first UI readback retained the final counters and omitted the outcome line. The listener was still active at 63.6 seconds. The other rows include the final outcome.

**Are the TXT answers getting through?** We timed exact TXT questions from the most recent successful local TXT send on either IP family. With a 10-second lifetime the delays were 7.8, 7.9, 7.8, 7.9, 7.8 and 7.8 seconds. Changing only TXT lifetime to 30 seconds gave an early 1.0-second repeat followed by 23.4 and 23.3 seconds. The PTR lifetime stayed at 10 seconds. The roughly threefold change is strong evidence that a client cached TXT and refreshed it. The recurring gaps are close to the [80% refresh point for unique mDNS answers](https://www.rfc-editor.org/rfc/rfc6762.html#section-5.2). They cannot identify a process or explain the early repeat.

**Why no SRV?** [Apple’s DNS-SD guide](https://developer.apple.com/library/archive/documentation/Networking/Conceptual/dns_discovery_api/Articles/resolving.html) describes independent TXT monitoring. Apple’s [Bonjour resolver starts both queries](https://github.com/apple-oss-distributions/mDNSResponder/blob/d4658af3f5f291311c6aee4210aa6d39bda82bbe/mDNSShared/uds_daemon.c#L3465-L3475). The separated trials are consistent with a browser monitoring metadata without choosing this hotspot service for a connection.

**Can the sender learn the endpoint anyway?** We included SRV, TXT and addresses as additional records in the first PTR reply, as [RFC 6763 §12.1](https://www.rfc-editor.org/rfc/rfc6763.html#section-12.1) recommends. Questions for the fresh hostname are evidence a peer learned it from the reply. The name also occurs in address records, so these questions alone cannot prove that a client used the SRV port. A separate SRV lookup is unnecessary in this mode.

Both full replies produced hostname questions without an accepted connection. Changing the decimal flags to match the [ESP32-C5 receiver](https://github.com/Curtion/esp32-airdrop/blob/fbd34ee698730a3b73a95ea89377de34869be11e/main/mdns_wire.cpp#L14) did not change that outcome. The picker displayed **No People Found** during the 137 trials. Different picker-open times, packet loss and caching prevent ranking profiles by the totals.

For a separate Safari control we kept the full reply and flags 1019, closed the picker and started a fresh run. Safari opened the displayed URL. The Reno saw one hostname query and sent one response on each family, with zero browse and instance queries. It accepted a TCP connection at 26.0 seconds, including typing time. This verifies a reachable listener over the hotspot. The test closes the socket before TLS and cannot implement a recipient or verify a transfer.

### Transport hypothesis and workaround

[Apple describes peer-to-peer Wi-Fi for AirDrop discovery and connection](https://support.apple.com/guide/security/airdrop-security-sec2261183f4/web). The [airdrop-linux team](https://github.com/kimsherry/airdrop-linux/blob/996eab120073a66e3313e8750d1bee06f0147d76/README.md#L151-L161) observed cached LAN instances without a visible recipient and [reported a default AWDL interface check](https://github.com/kimsherry/airdrop-linux/blob/996eab120073a66e3313e8750d1bee06f0147d76/README.md#L217-L236) in a different iOS release (27.2). This makes interface selection a leading explanation. We cannot establish the exact decision on iOS 26.5.2 from Android hotspot measurements.

The [Linux control](../../experiments/README.md#linux-awdl-control) can put both the advertisement and TCP listener on an existing AWDL link using the same reply code. With compatible hardware, compare a hotspot-only run to an AWDL-only run and check for TCP on the direct interface. A connection only on AWDL would support the interface hypothesis. A failure on both paths leaves metadata, peer eligibility and transport setup open.

For the stock Reno, one candidate is the [ESP32-C5 USB bridge](../../experiments/README.md#esp32-c5-usb-bridge). [Curtion’s firmware](https://github.com/Curtion/esp32-airdrop) handles the direct radio and AirDrop protocols with a Windows host. The Android app would need a USB host implementation and local acceptance UI. Only the offline codec checks have been run here. A normal Android hotspot has no public switch to put its mDNS replies on the iPhone’s AWDL interface.

## Optional local iPhone diagnostics

Use a laptop you trust. The [libimobiledevice log reader](https://github.com/libimobiledevice/libimobiledevice/blob/844a88b8acaf531c6b80f8163b7a2f7ebb76b200/docs/idevicesyslog.1) can stream process-filtered messages from a paired iPhone. The laptop maintains the USB trust relationship. The Android project needs no iPhone pairing files or remote USB access.

Connect the unlocked iPhone by USB, approve trust locally if necessary and check that `idevicepair validate` succeeds. Keep its AirDrop picker closed and the receiver experiment open on the Reno. Choose a [receiver setting](../../experiments/README.md#staged-replies-on-the-reno-hotspot) and record it with the results. Run the helper on the laptop.

```sh
python3 docs/testing/ios-discovery-counts.py
```

The default mode requests `sharingd` messages only. If the tool supports `--syslog-relay`, try `python3 docs/testing/ios-discovery-counts.py --relay` for the legacy service. In relay mode the helper counts the local stream before applying process filters in Python. `connected` counts relay startup markers, so a single marker in the first window is normal. `lines` counts the other lines. `mentions` includes any reference to a target process. The process counters require a matching process name and PID in the prefix. Only mDNSResponder lines that contain `_airdrop._tcp` contribute to topic counts.

After ten seconds the helper prompts the operator to start the staged receiver on the Reno and open the iPhone picker. The second window lasts 50 seconds including preparation time. The script prints fixed categories and totals, discards message contents and terminates its log reader. Keep raw logs private. iOS may omit or redact messages. The two windows have different lengths and the totals count lines containing words. A mention of AWDL does not show a channel or prove a connection. An exclusion term does not identify what was filtered. This test gives no interactive shell or debugger access to Apple’s service.

On this laptop, `idevicesyslog 1.4.0` returned no matching lines in the default mode during the 0.3 repeat. With `--relay` during the 0.4 Receiving Off trial, the local helper returned these aggregate line counts.

| Window | sharingd | mDNSResponder | AirDrop | Bonjour | AWDL | Browse | Resolve | Discover | Connect | Interface | Exclusion |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Closed, 10 s | 301 | 202 | 52 | 6 | 1 | 12 | 0 | 15 | 1 | 1 | 1 |
| Picker cue, 50 s | 611 | 174 | 72 | 9 | 3 | 24 | 0 | 14 | 8 | 2 | 7 |

Both windows had zero AirDrop UI lines. The counts establish that the USB log stream was working. They cannot show which peer a message concerned, whether it was an error, or which transport iOS selected. For example, the eight lines matching “connect” do not establish eight connections. The Android listener accepted none during the test.

**Receiver 0.5 repeat with the USB helper.** We reran the 10-second separate profile with flags 137 after limiting the timing display to one sample per successful TXT send. The Reno counted 15 / 9 browse, 7 / 1 TXT and zero SRV, ANY and host questions (IPv4 / IPv6). It sent 17 / 7 replies without send errors. Gaps were 7.8, 28.5, 7.8, 8.1, 8.2 and 8.1 seconds. The longer gap is unexplained. The listener timed out after 90 seconds.

The updated helper checks for interface and exclusion terms together on a single discovery-related `sharingd` line, plus TXT and flag exclusions. Both windows reported zero lines from all three processes on this attempt. The USB sample gives no evidence for or against an interface check. Treat a window with no process lines as missing data.

Pair validation then succeeded on Kali. An eight-second unfiltered relay check showed one connection marker and 705 lines including the marker. Two lines mentioned a target process. We moved relay filtering into the helper to distinguish an empty stream from a lack of relevant process lines.

The repeat with the revised relay helper returned these local totals.

| Window | Relay connection markers | Other lines | Process mentions | sharingd | mDNSResponder | AirDrop UI | AirDrop | Bonjour | AWDL |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Closed, 10 s | 1 | 8,542 | 219 | 98 | 94 | 0 | 29 | 1 | 1 |
| Picker cue, 50 s | 0 | 1,670 | 5 | 0 | 5 | 0 | 0 | 0 | 0 |

The connection marker occurs at startup. The helper assigns lines by arrival time on the laptop. The large initial burst could include older messages. No same-line interface or metadata exclusion appeared in the closed sample. No `sharingd` lines appeared in the picker sample, even though the receiver counted 19 exact TXT requests in its first 39.5 seconds. At that point the Reno showed 11 / 8 TXT questions, zero SRV, ANY and host questions and no TCP connection. ADB lost the device before the final readback. The phone windows start independently and should not be aligned packet by packet.

## Offline checks

From the repository root with JDK 17 or later and Python 3, test compressed names, class and type matching, response rejection, truncation, invalid pointers and the two Python control packets.

```sh
fixture_classes=$(mktemp -d)
javac -d "$fixture_classes" \
  shared/mdns/src/main/java/dev/airdroid/probe/*.java \
  docs/testing/MdnsQuestionsFixture.java \
  experiments/lan-receiver/src/main/java/dev/airdroid/probe/ServiceAnswers.java \
  experiments/lan-receiver/src/main/java/dev/airdroid/probe/StagedReceiver.java \
  experiments/lan-receiver/ServiceAnswersFixture.java
java -cp "$fixture_classes" dev.airdroid.probe.MdnsQuestionsFixture \
  $(python3 -c 'import runpy; m=runpy.run_path("docs/testing/lan-control.py"); print(m["questions"]().hex(), m["packet"]("192.0.2.42", 6).hex())')
java -cp "$fixture_classes" dev.airdroid.probe.ServiceAnswersFixture
python3 docs/testing/ios-discovery-counts-fixture.py
```

The second fixture checks 14 replies byte for byte, including TXT-only, SRV-only, mixed questions and full browse responses. It also checks per-record rate limits and TXT timing. It prints each synthetic packet in hexadecimal. The Python fixture checks the USB helper against synthetic messages, including process names mentioned by another process and private fields that must never appear in the output.
