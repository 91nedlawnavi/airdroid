# AirDrop transport experiments

The stock Android probe can hear an AirDrop Bluetooth announcement. Reaching a recipient’s AirDrop service requires a network path as well. These experiments test individual parts of that path. Run the commands from the repository root.

## Local network receiver

Can a stock iPhone initiate a connection when an Android app announces a receiver on the existing hotspot? The [receiver test app](lan-receiver/src/main/java/dev/airdroid/probe/reverse/ReceiverActivity.java) uses Android 16 and the same SDK and Gradle versions as the [main probe](../README.md#build-and-install).

```sh
./gradlew -p experiments/lan-receiver assembleDebug
adb install -r experiments/lan-receiver/build/outputs/apk/debug/airdrop-lan-receiver-test-debug.apk
```

1. Connect the iPhone to the Android phone’s existing hotspot. Stop any synthetic service publisher and let its records expire.
2. Open **AirDrop LAN receiver test** on Android and **Share → AirDrop** on the iPhone. Tap **Start receiver test** on Android and keep both apps visible. Record the displayed port, registration status and outcome. Android’s `dumpsys servicediscovery` can confirm the interface used.
3. Close the iPhone picker. Tap **Start receiver test** again. In Safari on the iPhone, open `http://<hotspot-router-address>:<displayed-port>/`. Find the router address in the iPhone’s Wi-Fi network details. The app closes the first TCP connection immediately, so Safari can report a page load error. Read the connection result on Android.

The diagnostic opens TCP port 8770 if available, otherwise an assigned port. It publishes a fresh 12-digit hexadecimal instance of `_airdrop._tcp` with test TXT value `flags=137` using Android’s DNS-SD implementation. The TCP listener and advertisement stop after the first connection, a manual stop, loss of foreground or 60 seconds. It reads no application data and records no peer address. This test ends before TLS, AirDrop discovery requests, recipient listing or file acceptance. [Owly service record specification](https://github.com/t4t5/owly/blob/b611c3024924cf9fa20a048dfeaaafd3ce1e39c2/docs/SPEC.md#5-discovery-layer-mdns--dns-sd)

On December 18, 2026 UTC, the OPPO Reno14 5G registered the service on hotspot interface `ap0`, port 8770. No TCP connection arrived while the iPhone 13 mini’s picker was open for the 60-second run. The second run accepted a connection 30.5 seconds after starting, during the manual Safari check. The elapsed time includes the operator entering the address. The browser control tests TCP reachability. It leaves iOS service discovery and AirDrop compatibility unresolved. [Full phone test log](../docs/testing/bluetooth-comparison.md#reno14-and-iphone-13-mini-test-log)

### Staged replies on the Reno hotspot

The **Answer picker in stages** button runs receiver 0.5 on `ap0`. Choose the reply mode in the menu below the button. The other button, **Start receiver test**, still uses Android’s own registration with `flags=137` and ignores these settings.

| Reply mode | First PTR reply | Reply to a TXT question |
| --- | --- | --- |
| **TXT and SRV separately** (default) | Instance name | TXT alone. Only SRV or ANY for this instance reveals the endpoint. |
| **TXT + SRV together** | Instance name | TXT and SRV |
| **TXT + SRV with addresses** | Instance name | TXT and SRV with addresses as additional records |
| **Full details with browse (RFC 6763)** | Instance name plus SRV, TXT and addresses as additional records | TXT with SRV and addresses as additional records |

The last mode offers the endpoint even to a client that never asks for SRV. It follows the [DNS-SD recommendation for PTR replies](https://www.rfc-editor.org/rfc/rfc6763.html#section-12.1). An explicit question for the same record puts it in the answer section just once. Address records use the private IPv4 and link-local IPv6 addresses available on the hotspot.

1. Close the iPhone picker. Keep both phones unlocked on the Reno hotspot. Leave Safari closed. Start with both boxes clear. Tap **Answer picker in stages** on Android, then open **Share → AirDrop** on iPhone. Do not select a recipient.
2. Record both count rows, the TXT intervals, the TCP outcome and the picker display. Close the picker between trials. Each run uses a fresh service instance and hostname.
3. Repeat **TXT and SRV separately** with **Use 30 s TXT lifetime**. This changes only the TXT cache lifetime. Compare the delays between a successful local TXT send and a later TXT question. The display shows up to ten delays to one decimal place. It uses the latest send across both families, ignores questions within 0.5 seconds of that send and records at most one delay per send. Use recurring delays to check for cache refreshes.
4. Clear the lifetime box and try **Full details with browse**. Compare with **Use flags=1019** under the same conditions. This substitutes the decimal value in the [ESP32-C5 advertisement](https://github.com/Curtion/esp32-airdrop/blob/fbd34ee698730a3b73a95ea89377de34869be11e/main/mdns_wire.cpp#L14). Look for a TCP connection. Zero SRV questions are expected if the sender already has the record.
5. For a separate control, keep the picker closed, start a new run and enter the displayed `http://…local:8770/` address in iPhone Safari. Use the displayed port if different. The listener closes the first connection immediately, so Safari may show an error.

The receiver multicasts each record group at most once per second per family. It stops on the first TCP connection, manual stop, backgrounding or 90 seconds. Records expire after 10 seconds except when the 30-second TXT option is enabled. **Sent** counts local transmissions. **TXT sent** includes additional records. The receiver counts questions even when it suppresses a reply. It stores no peer identity, contact information or application data. This diagnostic subset of mDNS lacks a general service registry and conflict handling. [Hardware results and interpretation](../docs/testing/picker-questions.md#txt-refresh-and-first-browse-replies)

### Linux AWDL control

The [desktop control](lan-receiver/AwdlControl.java) uses the Android experiment’s question parser, response encoder and counters. It requires an **existing, working** `awdl0` interface with a link-local IPv6 address. It cannot create a radio link, alter the driver or receive a file. It binds TCP 8770 to that address and joins the IPv6 mDNS group on the same interface. The IPv4 row will say **Group unavailable** by design.

[Owly’s Linux hardware reports](https://github.com/t4t5/owly/blob/b611c3024924cf9fa20a048dfeaaafd3ce1e39c2/README.md#L115-L149) include a successful test on a USB MT7612U (`0e8d:7612`) and a failed test on an Intel 8265 (`8086:24fd`, the ID on this bench). The latter had firmware resets on another machine. Results may vary with firmware and kernel. An exclusive radio session can disconnect regular Wi-Fi. Use a separate, compatible adapter or an independent connection for the test. Leave other AirDrop receivers stopped during the comparison.

With JDK 17 or newer, build from the repository root.

```sh
classes=$(mktemp -d)
javac --release 17 -d "$classes" \
  shared/mdns/src/main/java/dev/airdroid/probe/*.java \
  experiments/lan-receiver/src/main/java/dev/airdroid/probe/ServiceAnswers.java \
  experiments/lan-receiver/src/main/java/dev/airdroid/probe/StagedReceiver.java \
  experiments/lan-receiver/AwdlControl.java
jar --create --file "$classes/awdl-control.jar" --main-class dev.airdroid.probe.AwdlControl -C "$classes" dev
java -jar "$classes/awdl-control.jar"
```

Open the iPhone picker at the listening cue. Record whether separate TXT and SRV replies elicit an SRV question or incoming TCP within 90 seconds. Close the picker and repeat with `java -jar "$classes/awdl-control.jar" full` to offer the endpoint in the first reply. Both modes use decimal flags 137 and 10-second records. If neither gets a browse, verify the link with a working AWDL receiver before drawing conclusions. A TCP connection only on AWDL would support the [interface hypothesis](../docs/testing/picker-questions.md#transport-hypothesis-and-workaround). The listener closes immediately, before the AirDrop handshake.

For an offline check, we used an isolated Linux network namespace with two ends of a virtual Ethernet pair. An IPv6 test client obtained TXT and SRV separately in the default mode and read the endpoint directly from the PTR reply in full mode. Both accepted TCP. This tests the software path only. A physical AWDL trial remains open.

## ESP32-C5 USB bridge

An external radio could supply Apple Wireless Direct Link (AWDL) while the Android app uses USB host mode. The Reno14 CPH2737 reports `android.hardware.usb.host` and OPPO lists USB OTG support. Physical adapter compatibility still needs testing. [OPPO specifications](https://www.oppo.com/ae/smartphones/series-reno/reno14/specs/) · [Android USB host API](https://developer.android.com/develop/connectivity/usb/host)

Run the offline check with Python 3, JDK 21 and a C++20 compiler available as `g++`.

```sh
python3 experiments/esp32-c5/verify.py
```

The [Java fixture](esp32-c5/BridgeFixture.java) produces seven USB protocol v2 frames for a synthetic 8,193-byte file. The [C++ harness](esp32-c5/decode.cpp) feeds 64-byte chunks to the firmware decoder. It verifies the two HELLO payloads, send request, three data frames, file contents and checksum. The firmware then builds an AirDrop `/Ask` binary property list. Python checks the name, size and sender, then repeats the decode with a flipped bit. Both the valid stream and rejection of the corrupt frame passed. A physical USB session, flow control, radio exchange and transfer to an iPhone remain untested.

The four files in [upstream](esp32-c5/upstream) are unchanged copies of the frame and send codecs from Curtion’s v0.0.6 release. The directory includes the project’s MIT license. [Pinned sources](https://github.com/Curtion/esp32-airdrop/tree/fbd34ee698730a3b73a95ea89377de34869be11e/main) · [USB protocol](https://github.com/Curtion/esp32-airdrop/blob/fbd34ee698730a3b73a95ea89377de34869be11e/docs/protocol.md)

The generated `/Ask` omits `SenderRecordData`. Two hardware projects report that including an empty data field affected whether an iPhone displayed an offer in Everyone mode. A live comparison should check the native prompt and require the recipient’s acceptance. [C5 AirDrop measurements](https://github.com/mvoss96/c5-airdrop/blob/main/docs/lessons.md#L362) · [ESP32Drop sender notes](https://github.com/s-iwaki-d/ESP32Drop/blob/92bdc1221924ca522f3ccbebbd9353612ce5b2d7/ESP32Drop/src/airdrop/ad_send.cpp#L556)

## Other open-source leads

| Project | Relevance to the stock Reno14 |
| --- | --- |
| [Owly](https://github.com/t4t5/owly) | Documents the anonymous version 3 Bluetooth advertisement used by v0.5 and provides Linux AWDL and AirDrop implementations. The Android app still needs an accessible radio backend. |
| [Universal AirDrop](https://github.com/Hritish-Narayanan/Airdrop-Reverse-Engineering/blob/73cacd6e9f9da417ebe1bd7b9cf3a16b8403434f/docs/COMPATIBILITY_MATRIX.md#L27) | Uses LAN and hotspot discovery. Its test log describes a Mac running the project’s CLI, and its matrix lists physical iPhone testing as pending. |
| [Qualcomm AirDrop](https://github.com/Th0rgal/qualcomm-airdrop) and [MT6991 AirDrop](https://github.com/Anton7444/MT6991-Airdrop) | Report Android interoperability with root and device-specific drivers. The Reno14 uses a different MediaTek platform. [OPPO Reno14 Android 16 kernel sources](https://github.com/oppo-source/android_kernel_modules_and_devicetree_oppo_mt6897/tree/oppo/mt6897_b_16.0.0_reno14) |
| [NekoDrop](https://github.com/zheznanohana/nekodrop/blob/810df577c90dfe18a928b773f93efee9283067b9/docs/readme/README.en.md#L65) | Documents an OPPO Share to AirDrop relay through a Windows computer with compatible Wi-Fi hardware. The OPPO integration is experimental. |
