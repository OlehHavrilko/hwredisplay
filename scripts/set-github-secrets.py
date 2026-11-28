"""Загружает секреты GitHub Actions из локального файла ключей.

Токен берётся из переменной окружения GITHUB_TOKEN и никогда не пишется на диск.
Значения шифруются открытым ключом репозитория (libsodium sealed box), как это
делает официальный API.

Пример:
    python scripts/set-github-secrets.py --repo OlehHavrilko/hwredisplay \
        --keystore .tooling/signing/hardwaredisplay-release.jks \
        --properties .tooling/signing/keystore.properties
"""

import argparse
import base64
import json
import os
import sys
import urllib.request

from nacl import encoding, public


def api(url: str, token: str, data: dict | None = None, method: str = "GET"):
    body = json.dumps(data).encode() if data is not None else None
    request = urllib.request.Request(url, data=body, method=method)
    request.add_header("Authorization", f"Bearer {token}")
    request.add_header("Accept", "application/vnd.github+json")
    request.add_header("X-GitHub-Api-Version", "2022-11-28")
    request.add_header("User-Agent", "hardwaredisplay")
    if body is not None:
        request.add_header("Content-Type", "application/json")
    with urllib.request.urlopen(request, timeout=60) as response:
        return json.loads(response.read().decode() or "{}")


def sealed(public_key: str, value: str) -> str:
    key = public.PublicKey(public_key.encode(), encoding.Base64Encoder())
    box = public.SealedBox(key)
    return base64.b64encode(box.encrypt(value.encode())).decode()


def parse_properties(path: str) -> dict[str, str]:
    values = {}
    with open(path, encoding="utf-8") as handle:
        for line in handle:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            key, _, value = line.partition("=")
            values[key.strip()] = value.strip()
    return values


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo", required=True)
    parser.add_argument("--keystore", required=True)
    parser.add_argument("--properties", required=True)
    parser.add_argument("--extra", action="append", default=[], help="NAME=path для дополнительных файлов")
    args = parser.parse_args()

    token = os.environ.get("GITHUB_TOKEN")
    if not token:
        print("Нет GITHUB_TOKEN", file=sys.stderr)
        return 1

    props = parse_properties(args.properties)
    payload = {
        "ANDROID_KEYSTORE_BASE64": base64.b64encode(open(args.keystore, "rb").read()).decode(),
        "ANDROID_KEYSTORE_PASSWORD": props.get("storePassword", ""),
        "ANDROID_KEY_ALIAS": props.get("keyAlias", ""),
        "ANDROID_KEY_PASSWORD": props.get("keyPassword", ""),
    }

    for item in args.extra:
        name, _, path = item.partition("=")
        payload[name] = base64.b64encode(open(path, "rb").read()).decode()

    key = api(f"https://api.github.com/repos/{args.repo}/actions/secrets/public-key", token)
    for name, value in payload.items():
        if not value:
            print(f"пропуск {name}: пусто")
            continue
        api(
            f"https://api.github.com/repos/{args.repo}/actions/secrets/{name}",
            token,
            {"encrypted_value": sealed(key["key"], value), "key_id": key["key_id"]},
            "PUT",
        )
        print(f"секрет {name} обновлён")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
