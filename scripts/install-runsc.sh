#!/bin/sh
# Installs gVisor's runsc, which gives sandboxes a kernel of their own, and asf-runsc (deploy/asf-runsc), which
# rootless Podman needs around it. The release and its checksum are pinned here, and nowhere else: to update, change
# both and run scripts/verify.sh isolation.
#
#   sudo scripts/install-runsc.sh              into /usr/local/bin, where Docker and Podman look
#   scripts/install-runsc.sh <directory>       elsewhere, without root
set -eu

release=20261214.0
# Of gvisor.tar.zstd for x86_64, as https://github.com/google/gvisor/releases lists it too (SHA512SUMS).
checksum=0017f87e94d855d103158a2d506933ba9ea047010d3edeaba5c8e93a6813a18c5fdb0e9e6c98b9605d8e8377244a121a9937eb0aec4154b4fa6d3c3bef6c51fb

fail() {
    echo "$0: $1" >&2
    exit 1
}

directory=${1:-/usr/local/bin}
[ "$(uname -m)" = x86_64 ] || fail "only x86_64 is pinned, not $(uname -m)"
[ -d "$directory" ] && [ -w "$directory" ] || fail "cannot write to $directory; run it with sudo, or name a directory"
command -v zstd > /dev/null || fail "zstd is not installed"
here=$(cd "$(dirname "$0")" && pwd)

download=$(mktemp -d)
trap 'rm -rf "$download"' EXIT
archive=$download/gvisor.tar.zstd
curl -fsSL --retry 3 -o "$archive" \
    "https://storage.googleapis.com/gvisor/releases/release/$release/x86_64/gvisor.tar.zstd"
echo "$checksum  $archive" | sha512sum --check --status \
    || fail "the download does not have the checksum of release $release; nothing was installed"
# runsc runs the programs of gvisor-bin/, which it looks for next to itself.
tar --zstd -xf "$archive" -C "$directory" --no-same-owner
install -m 755 "$here/../deploy/asf-runsc" "$directory/asf-runsc"
echo "Installed runsc $release and asf-runsc into $directory."
