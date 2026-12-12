#!/usr/bin/env bash
# Verifies the SHA-256 of every jar that the build resolves against dependency-checksums.txt, the counterpart of the
# Gradle repositories' verification metadata (docs/development/dependency-reproducibility.md).
#
# It asks sbt for the jars of
#   - every project's update, all configurations (compile, test, the Scala compiler and scaladoc tools, and the
#     scalafmt-core that sbt-scalafmt loads), with coverage on, and the Scala compiler and its sbt bridge;
#   - the released jars of apiBaselineVersion that the public API check (MiMa) compares the modules with;
#   - the meta-build (reload plugins): the plugins, their dependencies, and sbt's own jars.
# Each jar is keyed by its path in the coursier cache (https/repo1.maven.org/maven2/...), or in sbt's boot directory
# (sbt-boot/...), so the list is the same on every machine. The development core of .rdg-local-repo is built on each
# machine and is left out by name; a released core (no -dev. in coreVersion) is verified like any other jar.
#
# It fails for a jar whose digest differs, a jar that the list lacks, and an entry that is no longer resolved.
# sbt runs with --no-global, so the user's global plugins and settings take no part.
#
# With --whole-cache, which CI uses after a build that started with an empty coursier cache, it also requires every
# jar in that cache to be in the list: by its path, or as one of sbt's own jars (an sbt-boot/ entry of the same file
# name and digest). That catches a jar that sbt or a plugin downloads outside every task this script asks.
#
# Usage: scripts/verify_dependency_checksums.sh                 verify
#        scripts/verify_dependency_checksums.sh --whole-cache   verify, and every jar of the coursier cache too
#        scripts/verify_dependency_checksums.sh --write         rewrite dependency-checksums.txt after a reviewed update
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
list="$repo_root/dependency-checksums.txt"
mode=verify
case "${1:-}" in
  "") ;;
  --write) mode=write ;;
  --whole-cache) mode=whole-cache ;;
  *)
    echo "Usage: $0 [--write | --whole-cache]" >&2
    exit 2
    ;;
esac

cd "$repo_root"
build_listing="$repo_root/target/rdg-resolved-jars.txt"
meta_listing="$repo_root/project/target/rdg-resolved-jars.txt"
sbt_log="$repo_root/target/rdg-checksums-sbt.log"
rm -f "$build_listing" "$meta_listing"
mkdir -p "$repo_root/target"
if ! sbt --no-global -batch coverage rdgResolvedJars "reload plugins" rdgResolvedJars >"$sbt_log" 2>&1; then
  cat "$sbt_log" >&2
  echo "sbt could not list the resolved jars." >&2
  exit 1
fi

python3 -I - "$mode" "$list" "$build_listing" "$meta_listing" <<'PYTHON'
import hashlib, pathlib, re, sys

mode, list_path, *listings = sys.argv[1:]
development_core = re.compile(r"random-data-generator-core-[0-9]+\.[0-9]+\.[0-9]+-dev\.[0-9a-f]{12}\.jar$")


def key(path):
    """The jar's path relative to the coursier cache or to sbt's boot directory, or None for the development core."""
    text = path.as_posix()
    if development_core.search(text) and "/.rdg-local-repo/" in text:
        return None
    for marker, prefix in (("/https/", "https/"), ("/http/", "http/")):
        if marker in text:
            return prefix + text.split(marker, 1)[1]
    if "/boot/" in text:
        return "sbt-boot/" + text.split("/boot/", 1)[1]
    raise SystemExit(f"{text} is neither in the coursier cache nor in sbt's boot directory; "
                     "find out which resolver supplied it before recording it.")


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for block in iter(lambda: handle.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


resolved = {}
cache_roots = set()
for listing in listings:
    for line in pathlib.Path(listing).read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        jar = pathlib.Path(line)
        name = key(jar)
        if name is not None:
            resolved[name] = sha256(jar)
            for marker in ("/https/", "/http/"):
                if marker in jar.as_posix():
                    cache_roots.add(jar.as_posix().split(marker, 1)[0])

if mode == "write":
    lines = [f"{digest}  {name}" for name, digest in sorted(resolved.items())]
    header = ["# SHA-256 of every jar the build resolves; scripts/verify_dependency_checksums.sh checks it and",
              "# --write records it after a reviewed update. Paths are relative to the coursier cache or sbt's boot",
              "# directory."]
    pathlib.Path(list_path).write_text("\n".join(header + lines) + "\n", encoding="utf-8")
    print(f"Recorded {len(lines)} jars in dependency-checksums.txt.")
    sys.exit(0)

recorded = {}
for line in pathlib.Path(list_path).read_text(encoding="utf-8").splitlines():
    if line.startswith("#") or not line.strip():
        continue
    digest, name = line.split(None, 1)
    recorded[name.strip()] = digest

problems = []
for name, digest in sorted(resolved.items()):
    if name not in recorded:
        problems.append(f"not in the list: {name} (sha256 {digest})")
    elif recorded[name] != digest:
        problems.append(f"changed: {name} is {digest}, the list records {recorded[name]}")
for name in sorted(set(recorded) - set(resolved)):
    problems.append(f"no longer resolved: {name}")
if mode == "whole-cache":
    boot = {(name.rsplit("/", 1)[-1], digest) for name, digest in recorded.items() if name.startswith("sbt-boot/")}
    cached = 0
    for root in sorted(cache_roots):
        for jar in sorted(pathlib.Path(root).rglob("*.jar")):
            cached += 1
            name = jar.relative_to(root).as_posix()
            if name in recorded:
                continue
            if (jar.name, sha256(jar)) in boot:
                continue
            problems.append(f"in the coursier cache but in no entry: {name}")
    print(f"Checked {cached} jars of the coursier cache ({', '.join(sorted(cache_roots))}).")
if problems:
    print("Dependency checksum verification failed:", file=sys.stderr)
    for problem in problems:
        print(f" - {problem}", file=sys.stderr)
    print("After a reviewed dependency update, record the jars with scripts/verify_dependency_checksums.sh --write.",
          file=sys.stderr)
    sys.exit(1)
print(f"Dependency checksums verified: {len(resolved)} jars match dependency-checksums.txt.")
PYTHON
