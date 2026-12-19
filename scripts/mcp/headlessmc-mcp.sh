#!/usr/bin/env bash
# Launch the HeadlessMc MCP server (stdio) for macOS or Linux.
# Downloads the pinned native release on first use into .tools/headlessmc-mcp/.
set -euo pipefail

VERSION="0.1.0"
script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd "${script_dir}/../.." && pwd)"

os="$(uname -s)"
arch="$(uname -m)"
case "${os}" in
  Darwin)
    case "${arch}" in
      arm64) asset="headlessmc-mcp-macos-arm64"; sha="8609a2c1787cbb9fe94c4e7c1ce71c9f1562465c63f552d2ce820d9715de0be6" ;;
      x86_64) asset="headlessmc-mcp-macos-x64"; sha="e01980580d78c86a0a5efb763bb10f06cb26d07762ba81062aad8c4bade22708" ;;
      *) echo "headlessmc-mcp: unsupported macOS arch: ${arch}" >&2; exit 1 ;;
    esac
    ;;
  Linux)
    case "${arch}" in
      x86_64) asset="headlessmc-mcp-linux-x64"; sha="d219ea8f097fd69b2776d2ec758f5b9cc2d06529cf04eeaccc850c226834f142" ;;
      aarch64|arm64) asset="headlessmc-mcp-linux-arm64"; sha="86cdea5d4fe03c12caea1187afec7a41980a98fe15c0d89d699f4a14ad6b5b6a" ;;
      *) echo "headlessmc-mcp: unsupported Linux arch: ${arch}" >&2; exit 1 ;;
    esac
    ;;
  *)
    echo "headlessmc-mcp wrapper supports macOS and Linux (got ${os})." >&2
    exit 1
    ;;
esac

dir="${repo_root}/.tools/headlessmc-mcp/${VERSION}"
bin="${dir}/${asset}"

if [ ! -x "${bin}" ]; then
  mkdir -p "${dir}"
  tmp="${bin}.part"
  url="https://github.com/headlesshq/headlessmc-mcp/releases/download/${VERSION}/${asset}"
  echo "headlessmc-mcp: downloading ${asset} v${VERSION}..." >&2
  curl -fSL --retry 3 --connect-timeout 15 -o "${tmp}" "${url}"
  if command -v shasum >/dev/null 2>&1; then
    actual="$(shasum -a 256 "${tmp}" | awk '{print $1}')"
  else
    actual="$(sha256sum "${tmp}" | awk '{print $1}')"
  fi
  if [ "${actual}" != "${sha}" ]; then
    rm -f "${tmp}"
    echo "headlessmc-mcp: checksum mismatch for ${asset} (expected ${sha}, got ${actual})" >&2
    exit 1
  fi
  chmod +x "${tmp}"
  mv "${tmp}" "${bin}"
fi

exec "${bin}" "$@"
