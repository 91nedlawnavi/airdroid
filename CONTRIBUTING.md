# Contributing to airdroid

Device reports are useful even when the probe finds nothing. Start with the [Reno14 and iPhone 13 mini test log](docs/testing/reno14-iphone13-mini.md) to see how individual discovery checks are recorded.

1. [Build and install the probe](README.md#build-and-install). Run the [device checks](README.md#try-the-probe-on-a-reno14) on phones you can test together.
2. Record the probe version or commit, exact Android model and OS build, iPhone model and iOS version, AirDrop setting, and whether the phones share a Wi-Fi network. Note whether the iPhone’s picker was open during each Bluetooth scan.
3. [Open a device test issue](https://github.com/91nedlawnavi/airdroid/issues/new?template=device-test.md). Paste the relevant probe messages and label each step **Pass**, **No match**, **Error**, or **Not tested**. Remove device serial numbers, network names, addresses, and account details from pasted output.

For code changes, run `./gradlew :app:assembleDebug :app:lintDebug`. Include your device test results in the pull request when the change affects discovery. Local build success and hardware observations answer different questions, so report both where available.
