#!/usr/bin/env bash
# Fetch the compile-time dependencies that are not published to a public Maven repository.
#
# The original build resolved red.jackf:whereisit / red.jackf:jackfredlib from the private
# GitHub Packages repositories (ponuing/WhereIsIt, ponuing/JackFredLib) and expected
# Litematica/malilib jars in ./libs. Without a GitHub token that build cannot resolve anything,
# so this script pulls the same versions from public sources instead:
#
#   WhereIsIt    -> GitHub Releases -> installed into the local Maven repository (~/.m2)
#   JackFredLib  -> nested inside WhereIsIt, extracted into libs/jackfredlib
#   Litematica / malilib -> Modrinth -> libs/
#
# Usage: scripts/fetch-deps.sh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
M2="${M2_REPO:-$HOME/.m2/repository}"
WHEREISIT_VERSION="2.7.4+1.21.11"
JACKFREDLIB_VERSION="0.10.6+1.21.11"
MC_VERSION="1.21.11"

command -v python3 >/dev/null || { echo "python3 is required" >&2; exit 1; }

echo "==> WhereIsIt ${WHEREISIT_VERSION} (GitHub release)"
python3 - "${WHEREISIT_VERSION}" "${M2}" "${ROOT}" <<'PY'
import io, os, sys, urllib.request, zipfile

wi, m2, root = sys.argv[1:4]
tag = "v" + wi.replace("+", "%2B")
url = "https://github.com/ponuing/WhereIsIt/releases/download/" + tag + "/whereisit-" + wi + ".jar"
ua = {"User-Agent": "chesttracker-maintenance/1.0"}

print("  downloading", url, flush=True)
jar = urllib.request.urlopen(urllib.request.Request(url, headers=ua), timeout=180).read()

dest = os.path.join(m2, "red/jackf/whereisit", wi)
os.makedirs(dest, exist_ok=True)
open(os.path.join(dest, "whereisit-" + wi + ".jar"), "wb").write(jar)
pom = (
    '<?xml version="1.0" encoding="UTF-8"?>\n'
    '<project xmlns="http://maven.apache.org/POM/4.0.0">\n'
    '  <modelVersion>4.0.0</modelVersion>\n'
    '  <groupId>red.jackf</groupId>\n'
    '  <artifactId>whereisit</artifactId>\n'
    '  <version>' + wi + '</version>\n'
    '  <packaging>jar</packaging>\n'
    '</project>\n'
)
open(os.path.join(dest, "whereisit-" + wi + ".pom"), "w", encoding="utf-8").write(pom)

# Loom does not expose jars nested inside a mod dependency to the compile classpath,
# so extract the JackFredLib modules into libs/jackfredlib (added as modCompileOnly).
out = os.path.join(root, "libs/jackfredlib")
os.makedirs(out, exist_ok=True)

def extract_jackfredlib(data, depth=0):
    """WhereIsIt nests the jackfredlib *mod* jar, which in turn nests the module jars."""
    with zipfile.ZipFile(io.BytesIO(data)) as z:
        for n in z.namelist():
            name = os.path.basename(n)
            if not (n.startswith("META-INF/jars/") and name.startswith("jackfredlib-") and name.endswith(".jar")):
                continue
            inner = z.read(n)
            if depth == 0:
                # the outer jackfredlib jar is only a container, descend into it
                extract_jackfredlib(inner, 1)
            else:
                open(os.path.join(out, name), "wb").write(inner)
                print("  extracted", name)

extract_jackfredlib(jar)
PY

echo "==> Litematica / malilib for Minecraft ${MC_VERSION} (Modrinth)"
python3 - "${MC_VERSION}" "${ROOT}" <<'PY'
import json, os, sys, urllib.request

mc, root = sys.argv[1:3]
ua = {"User-Agent": "chesttracker-maintenance/1.0"}
out = os.path.join(root, "libs")
os.makedirs(out, exist_ok=True)

def latest(slug):
    url = ("https://api.modrinth.com/v2/project/" + slug +
           "/version?game_versions=%5B%22" + mc + "%22%5D")
    data = json.loads(urllib.request.urlopen(
        urllib.request.Request(url, headers=ua), timeout=60).read())
    if not data:
        raise SystemExit("no " + slug + " build for Minecraft " + mc)
    return data[0]

for slug in ("litematica", "malilib"):
    v = latest(slug)
    f = v["files"][0]
    dest = os.path.join(out, f["filename"])
    if os.path.exists(dest):
        print("  already present:", f["filename"])
        continue
    print("  downloading", f["filename"], flush=True)
    blob = urllib.request.urlopen(
        urllib.request.Request(f["url"], headers=ua), timeout=180).read()
    open(dest, "wb").write(blob)
PY

echo
echo "Done. Now run: ./gradlew build"
