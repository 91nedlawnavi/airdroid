# v0.5 Bluetooth discovery comparison

The probe runs the same `_airdrop._tcp` DNS-SD browse with each Bluetooth announcement. The baseline preserves the manufacturer payload from v0.4. The anonymous v3 announcement follows Owly’s documented layout and leaves all contact hashes zero. [Owly Bluetooth wake specification](https://github.com/t4t5/owly/blob/b611c3024924cf9fa20a048dfeaaafd3ce1e39c2/docs/SPEC.md#L83)

| Probe button | Apple manufacturer payload (`0x004c`) |
| --- | --- |
| **Bluetooth baseline v0** | `05 12` followed by 18 zero bytes |
| **Bluetooth anonymous v3** | `05 12 40 TT TT TT 00 00 00 00 03 00 00 00 00 00 00 00 00 00`, where `TT TT TT` is a fresh random three-byte tag for each run |

Both use Android’s connectable, low-latency Bluetooth advertising mode. When Android confirms advertising startup, the probe browses for up to 15 seconds. A service match ends the run early. The probe stops the browse and advertisement when the run ends or its activity stops. A separate five-second deadline covers startup of the advertiser.

## Run the comparison

1. Keep both phones unlocked and near each other with Bluetooth on. Use the same local network for all runs. If the Android phone is already hosting a hotspot, leave it running and connect the iPhone to it. Record which interface Android uses for DNS-SD and whether it can receive a known service announcement from another client.
2. Set AirDrop to **Everyone for 10 Minutes** on the iPhone. Keep its picker closed and leave the receiving setting the same for all three runs.
3. Run **Look for AirDrop services**, **Bluetooth baseline v0**, and **Bluetooth anonymous v3**, waiting for each run to end. Allow Nearby devices if Android asks. Record each terminal message with the phone and OS versions. If a service appears on one pass, repeat in reverse order under the same conditions so a response from the previous pass is less likely to explain the difference.
4. As a separate Bluetooth receive check, use **Listen for AirDrop** with the iPhone idle and again with its AirDrop picker open. Record the advertised version if it appears. The app displays the version byte from a complete matching announcement and omits peer identities, tags, and contact fields.

An advertising success confirms Android started advertising. Receipt by the iPhone and its reaction are unverified. A service match means Android reported an AirDrop service on the local network. The probe does not resolve the peer or verify that the advertisement caused the match. A LAN miss means no service was reported in the browse window. The result is inconclusive for an iPhone response over AWDL, which the LAN browse cannot observe. See the [direct Wi-Fi test plan](direct-wifi.md) for the separate transport checks.

## Reno14 and iPhone 13 mini test log

Tested December 18, 2026 UTC on a stock OPPO Reno14 5G (CPH2737, Android 16, ColorOS 16.1.0) and an iPhone 13 mini (iOS 26.5.2). The Reno14 hosted the hotspot throughout. The iPhone joined it and had AirDrop set to **Everyone for 10 Minutes** for the comparison. The test APK used the v0.5.0 debug sources with a separate application ID (`dev.airdroid.probe.ad5`) and label (**airdroid probe 0.5**) so it could coexist with older signed builds.

| iPhone state | Probe action | Observed result |
| --- | --- | --- |
| Ready to receive, picker closed | Look for AirDrop services | No service in 15 seconds |
| Ready to receive, picker closed | Bluetooth baseline v0 | Advertising started. No service in 15 seconds |
| Ready to receive, picker closed | Bluetooth anonymous v3 | Advertising started. No service in 15 seconds |
| Idle, picker closed | Listen for AirDrop | No matching signal in 20 seconds |
| Picker opening and open | Listen for AirDrop twice | Both scans reported advertised version 3 |
| Picker open | Look for AirDrop services | No service in 15 seconds |

For each iPhone LAN run, Android’s `dumpsys servicediscovery` showed an active `_airdrop._tcp.local` browse on the tethered interface `ap0` with three queries sent. The two Bluetooth matches establish the observed version byte. The probe cannot identify the sender, confirm that the iPhone heard the Reno, or see a service advertised exclusively over Apple Wireless Direct Link (AWDL).

**Hotspot control.** After the iPhone runs, a laptop on the hotspot published a synthetic `airdroid-v05-control._airdrop._tcp.local` service over mDNS every two seconds for two minutes. Only the DNS records were published. Android logged the control name. The plain and v3 scans found the service on the first pass. The baseline missed it once and found it on retry. After publication ended, a fresh plain scan found no service in 15 seconds. This confirms the probe can receive a hotspot client’s announcement and shows why a single missed scan is inconclusive.

**Reverse test.** A [standalone receiver experiment](../../experiments/README.md#local-network-receiver) registered a test service on the Reno14 using Android’s DNS-SD API. The AirDrop picker was open on the iPhone for 60 seconds. The listener saw no TCP connection. A separate run received a TCP connection during a direct Safari request from the iPhone. This establishes IP reachability. Whether the iPhone saw the DNS-SD announcement or tried a different transport remains unknown.

The debug build, packet fixture and APK signature verification passed. Lint reported zero errors and nine warnings for attributes ignored on older Android versions, the default icon and available build tool updates.

## Reproduce the hotspot control

For a side-by-side debug build from the repository root, run the following commands. The Gradle init script gives this build the `.ad5` suffix and a versioned label. Use the normal [build instructions](../../README.md#build-and-install) for the default package.

```sh
./gradlew -I docs/testing/bench.init.gradle :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

After the iPhone comparison, run the publisher on a laptop connected to the hotspot. It uses Python 3’s standard library and the default IPv4 multicast interface. On a laptop with multiple connections, check that multicast goes to the hotspot.

```sh
python3 docs/testing/lan-control.py
```

Run the three probe modes again while the publisher is active. During a scan, check `adb shell dumpsys servicediscovery` for the `_airdrop._tcp` query, matching hotspot interface and control name. The system output can include other services and device information. Record only the relevant counts and result. Wait at least six seconds after the publisher exits for the records to expire, then repeat the plain scan.

## Check the packet layout

Run this fixture from the repository root with JDK 17 or later.

```sh
fixture_classes=$(mktemp -d)
javac -d "$fixture_classes" \
  app/src/main/java/dev/airdroid/probe/AirDropSignal.java \
  docs/testing/AirDropSignalFixture.java
java -cp "$fixture_classes" dev.airdroid.probe.AirDropSignalFixture
```
