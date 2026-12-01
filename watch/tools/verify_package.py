"""Inspect an actual Zeus .zab/.zpk without installing it or reading user data."""
import argparse
import hashlib
import io
import json
from pathlib import Path
import zipfile


def opened(data):
    archive = zipfile.ZipFile(io.BytesIO(data))
    assert archive.testzip() is None, "ZIP CRC error"
    return archive


def verify(package, source, mode):
    raw = package.read_bytes()
    bundle = opened(raw)
    manifest = None
    if package.suffix.lower() == ".zab":
        manifest = json.loads(bundle.read("manifest.json"))
        entries = manifest["zpks"]
        assert len(entries) == 1, "Expected a single-device bundle"
        entry = entries[0]
        assert entry["version"] == source["app"]["version"]
        assert sorted(item["deviceSource"] for item in entry["platforms"]) == [7930112, 7930113]
        zpk_raw = bundle.read(entry["name"])
        assert hashlib.md5(zpk_raw).hexdigest() == entry["md5"], "Manifest MD5 mismatch"
        bundle = opened(zpk_raw)
    else:
        assert package.suffix.lower() == ".zpk", "Use .zab or .zpk"
        zpk_raw = raw
    assert set(bundle.namelist()) == {"device.zip", "app-side.zip"}, "Unexpected package content"
    device = opened(bundle.read("device.zip"))
    app = json.loads(device.read("app.json"))
    assert app["configVersion"] in {"v2", "v3"}  # Zeus flattens v3 targets to v2.
    for key in ["appId", "appName", "appType", "version"]:
        assert app["app"][key] == source["app"][key], "App metadata mismatch: " + key
    assert app["permissions"] == source["permissions"] == [
        "device:os.ble", "data:user.hd.heart_rate", "device:os.local_storage"]
    assert app["runtime"]["apiVersion"] == source["runtime"]["apiVersion"]
    assert app["designWidth"] == 466
    assert sorted(item["deviceSource"] for item in app["platforms"]) == [7930112, 7930113]
    assert app["module"]["page"]["pages"] == ["page/index"]
    assert app["packageInfo"]["mode"] == mode
    assert app["debug"] is False
    for filename in ["app.bin", "page/index.bin", "assets/icon.png", "assets/gauge.png"]:
        assert len(device.read(filename)) > 100, "Missing/empty build artifact: " + filename
    side = opened(bundle.read("app-side.zip"))
    assert not any(name.endswith((".js", ".bin")) for name in side.namelist()), "Unexpected app-side code"
    return {"package": package.name, "version": app["app"]["version"], "mode": mode,
            "deviceSources": [7930112, 7930113], "permissions": app["permissions"],
            "api": app["runtime"]["apiVersion"], "deviceFiles": len(device.namelist()),
            "previewExpirySeconds": app["packageInfo"].get("expiredTime"),
            "bytes": len(raw), "sha256": hashlib.sha256(raw).hexdigest(),
            "zpkBytes": len(zpk_raw), "zpkSha256": hashlib.sha256(zpk_raw).hexdigest(), "passed": True}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("package", type=Path)
    parser.add_argument("--mode", required=True, choices=["production", "preview"])
    parser.add_argument("--source", type=Path, default=Path(__file__).resolve().parents[1] / "app.json")
    args = parser.parse_args()
    result = verify(args.package, json.loads(args.source.read_text(encoding="utf-8")), args.mode)
    print(json.dumps(result, ensure_ascii=True, indent=2))
