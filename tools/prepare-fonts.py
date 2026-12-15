"""Fetch pinned, OFL-licensed typefaces for Android resources. No runtime download."""
import hashlib
import pathlib
import time
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parents[1]
BASE = "https://raw.githubusercontent.com/google/fonts/99c71a05dd6b9e1224bd42d3ecef52ad91f72f65/ofl/"
FILES = [
    ("bricolagegrotesque/BricolageGrotesque%5Bopsz%2Cwdth%2Cwght%5D.ttf", "app/src/main/res/font/orbit_display.ttf", "9a4ca271ff84357bb8f8830ce71b85ea3571f731"),
    ("manrope/Manrope%5Bwght%5D.ttf", "app/src/main/res/font/orbit_body.ttf", "75274da58537d6123b14f2cd0c355ad4681fc2b3"),
    ("bricolagegrotesque/OFL.txt", "app/src/main/assets/licenses/bricolage-OFL.txt", "a397658a5c4ab27c349964553b7caca61a4346f6"),
    ("manrope/OFL.txt", "app/src/main/assets/licenses/manrope-OFL.txt", "e271172a9ed0cddc895aabb6509f1c7d880b492d"),
]
def git_sha(data):
    return hashlib.sha1(b"blob "+str(len(data)).encode("ascii")+b"\x00"+data).hexdigest()

for src, dest, sha in FILES:
    path = ROOT / dest
    if path.is_file() and git_sha(path.read_bytes()) == sha:
        print("Verified cached", dest)
        continue
    for attempt in range(3):
        try:
            with urllib.request.urlopen(BASE+src, timeout=25) as response:
                data = response.read(2_000_000)
            if git_sha(data) != sha:
                raise ValueError("Unexpected upstream file hash: "+src)
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
            print("Verified", dest)
            break
        except Exception as exc:
            if attempt == 2:
                raise RuntimeError("Could not prepare "+dest) from exc
            time.sleep(1+attempt)
print("Typography and OFL licenses ready.")
