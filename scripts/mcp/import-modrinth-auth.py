#!/usr/bin/env python3
"""Reuse the active Minecraft account from a local Modrinth App install in HeadlessMc.

Reads the active row from the Modrinth App SQLite database (`minecraft_users`) and writes
a HeadlessMc MCP compatible account entry to its auth store. No secrets are printed.

Supported data dirs (override with flags or env vars):
  Modrinth App:  macOS ~/Library/Application Support/ModrinthApp
                 Linux $XDG_DATA_HOME/ModrinthApp, ~/.local/share/ModrinthApp,
                       ~/.local/share/com.modrinth.ModrinthApp
  HeadlessMc:    macOS ~/Library/Application Support/headlessmc
                 Linux $XDG_DATA_HOME/headlessmc, ~/.local/share/headlessmc

After running, select the account in HeadlessMc (via the MCP `hmc` tool or CLI):
  account select <username>
and launch clients without offline=true to authenticate with that account.
Tokens expire; re-run this script after Modrinth App refreshes the account.
"""

import argparse
import base64
import json
import os
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import time
import uuid


def macos() -> bool:
    return sys.platform == "darwin"


def default_modrinth_dirs():
    if macos():
        return [os.path.expanduser("~/Library/Application Support/ModrinthApp")]
    candidates = []
    data_home = os.environ.get("XDG_DATA_HOME") or os.path.expanduser("~/.local/share")
    for name in ("ModrinthApp", "com.modrinth.ModrinthApp", "modrinth-app"):
        candidates.append(os.path.join(data_home, name))
    return candidates


def default_hmc_dirs():
    if macos():
        return [os.path.expanduser("~/Library/Application Support/headlessmc")]
    data_home = os.environ.get("XDG_DATA_HOME") or os.path.expanduser("~/.local/share")
    return [os.path.join(data_home, "headlessmc")]


def find_dir(explicit, env_var, candidates, marker, label):
    if explicit:
        if not os.path.exists(os.path.join(explicit, marker)):
            sys.exit(f"{label} dir {explicit!r} does not contain {marker}")
        return explicit
    if os.environ.get(env_var):
        d = os.environ[env_var]
        if not os.path.exists(os.path.join(d, marker)):
            sys.exit(f"{env_var}={d!r} does not contain {marker}")
        return d
    for d in candidates:
        if os.path.exists(os.path.join(d, marker)):
            return d
    sys.exit(
        f"Could not locate {label} ({marker}). Checked:\n  " + "\n  ".join(candidates)
        + f"\nPass --{label.split()[0].lower()}-dir or set {env_var}."
    )


def read_modrinth_user(modrinth_dir):
    """Copy the SQLite DB (+ WAL/SHM) so reading works while the Modrinth App is open."""
    tmp = tempfile.mkdtemp(prefix="modrinth-auth-")
    try:
        for suffix in ("", "-wal", "-shm"):
            src = os.path.join(modrinth_dir, "app.db" + suffix)
            if os.path.exists(src):
                shutil.copy2(src, os.path.join(tmp, "app.db" + suffix))
        con = sqlite3.connect(os.path.join(tmp, "app.db"))
        try:
            row = con.execute(
                "SELECT uuid, username, access_token, refresh_token, expires "
                "FROM minecraft_users WHERE active = 1"
            ).fetchone()
            if row is None:
                row = con.execute(
                    "SELECT uuid, username, access_token, refresh_token, expires "
                    "FROM minecraft_users ORDER BY expires DESC LIMIT 1"
                ).fetchone()
        finally:
            con.close()
        if row is None:
            sys.exit("No Minecraft account found in Modrinth App. Sign in via the Modrinth App first.")
        return row
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def generate_ec_keypair():
    """Generate an EC P-256 keypair in the DER base64 form MinecraftAuth expects."""
    if not shutil.which("openssl"):
        sys.exit("openssl is required to generate the HeadlessMc device keypair.")
    with tempfile.TemporaryDirectory(prefix="hmc-key-") as tmp:
        pem = os.path.join(tmp, "key.pem")
        subprocess.run(
            ["openssl", "ecparam", "-name", "prime256v1", "-genkey", "-noout", "-out", pem],
            check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )
        pub = subprocess.run(
            ["openssl", "pkey", "-in", pem, "-pubout", "-outform", "DER"],
            check=True, capture_output=True,
        ).stdout
        priv = subprocess.run(
            ["openssl", "pkcs8", "-topk8", "-nocrypt", "-in", pem, "-outform", "DER"],
            check=True, capture_output=True,
        ).stdout
    return {
        "algorithm": "EC",
        "publicKey": base64.b64encode(pub).decode(),
        "privateKey": base64.b64encode(priv).decode(),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--modrinth-dir", help="Modrinth App data dir (contains app.db)")
    parser.add_argument("--hmc-dir", help="HeadlessMc data dir (contains .auth)")
    args = parser.parse_args()

    modrinth_dir = find_dir(args.modrinth_dir, "MODRINTH_APP_DIR", default_modrinth_dirs(), "app.db", "Modrinth App")
    hmc_dir = find_dir(args.hmc_dir, "HMC_DATA_DIR", default_hmc_dirs(), "config.properties", "HeadlessMc")

    uuid_str, username, access_token, refresh_token, expires = read_modrinth_user(modrinth_dir)
    now = int(time.time())
    if expires <= now:
        print(f"WARNING: the Modrinth App token for {username} is expired; open/refresh the Modrinth App and re-run.",
              file=sys.stderr)

    auth_file = os.path.join(hmc_dir, ".auth", "default", ".accounts.json")
    os.makedirs(os.path.dirname(auth_file), mode=0o700, exist_ok=True)
    data = {"version": 0, "accounts": {}}
    if os.path.exists(auth_file):
        try:
            with open(auth_file, encoding="utf-8") as f:
                existing = json.load(f)
            if isinstance(existing.get("accounts"), dict):
                data["accounts"] = existing["accounts"]
                data["version"] = existing.get("version", 0)
        except (OSError, ValueError) as e:
            print(f"WARNING: could not read existing {auth_file}: {e}", file=sys.stderr)

    data["accounts"][username] = {
        "_saveVersion": 1,
        "msaApplicationConfig": {
            "clientId": "00000000402b5328",
            "scope": "service::user.auth.xboxlive.com::MBI_SSL",
            "environment": "LIVE",
        },
        "deviceType": "Win32",
        "deviceKeyPair": generate_ec_keypair(),
        "deviceId": str(uuid.uuid4()),
        "msaToken": {
            "_saveVersion": 1,
            "expireTimeMs": 0,
            "accessToken": "",
            "refreshToken": refresh_token,
        },
        "minecraftToken": {
            "_saveVersion": 1,
            "expireTimeMs": int(expires) * 1000,
            "type": "Bearer",
            "token": access_token,
        },
        "minecraftProfile": {
            "_saveVersion": 1,
            "id": uuid_str,
            "name": username,
        },
    }

    tmp_file = auth_file + ".tmp"
    with open(tmp_file, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2)
    os.chmod(tmp_file, 0o600)
    os.replace(tmp_file, auth_file)

    remaining_h = max(0, (expires - now) / 3600)
    print(f"Imported Modrinth App account '{username}' ({uuid_str})")
    print(f"Wrote {auth_file} (token valid ~{remaining_h:.1f}h)")
    print(f"Next: select the account in HeadlessMc (hmc tool): account select {username}")
    print("Then launch clients without offline=true. For rendered windows use headless=false.")


if __name__ == "__main__":
    main()
